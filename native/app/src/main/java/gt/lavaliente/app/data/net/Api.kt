package gt.lavaliente.app.data.net

import gt.lavaliente.app.data.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.TimeUnit

private val JSON_TYPE = "application/json".toMediaType()

/** Dónde se guardan los tokens. Aparte para poder probar `Api` sin un teléfono. */
interface TokenStore {
    var access: String?
    var refresh: String?
    var expiresAt: Long
    fun clear()
}

class VaultTokens(private val vault: Vault) : TokenStore {
    private var cached: String? = vault.get(ACCESS)
    override var access: String?
        get() = cached
        set(value) {
            cached = value
            if (value == null) vault.remove(ACCESS) else vault.put(ACCESS, value)
        }
    override var refresh: String?
        get() = vault.get(REFRESH)
        set(value) = if (value == null) vault.remove(REFRESH) else vault.put(REFRESH, value)
    override var expiresAt: Long = 0

    override fun clear() {
        cached = null
        expiresAt = 0
        vault.remove(ACCESS, REFRESH)
    }

    private companion object {
        const val ACCESS = "access"
        const val REFRESH = "refresh"
    }
}

/**
 * El único que habla con el servidor.
 *
 * Renueva la sesión por su cuenta y traduce todo lo que puede salir mal a tres
 * cosas: sin red ([Offline]), el servidor dijo que no ([Refused]) o hay que
 * volver a entrar ([SessionOver]).
 */
class Api(
    baseUrl: String,
    private val tokens: TokenStore,
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .build(),
) {
    private val root = "$baseUrl/api/v1".toHttpUrl()
    private val refreshing = Mutex()

    /** Lo llama cuando la sesión ya no se puede renovar. */
    var onSessionOver: () -> Unit = {}

    val signedIn: Boolean get() = tokens.refresh != null

    suspend fun get(path: String, vararg query: Pair<String, Any?>): JsonElement = call("GET", path, null, query)
    suspend fun post(path: String, body: JsonElement? = null): JsonElement = call("POST", path, body?.asBody() ?: EMPTY)
    suspend fun put(path: String, body: JsonElement): JsonElement = call("PUT", path, body.asBody())
    suspend fun patch(path: String, body: JsonElement): JsonElement = call("PATCH", path, body.asBody())
    suspend fun delete(path: String, body: JsonElement? = null): JsonElement = call("DELETE", path, body?.asBody())

    suspend fun getObject(path: String, vararg query: Pair<String, Any?>): JsonObject = get(path, *query) as JsonObject
    suspend fun getList(path: String, vararg query: Pair<String, Any?>): List<JsonObject> =
        (get(path, *query) as JsonArray).filterIsInstance<JsonObject>()

    suspend fun putImage(path: String, bytes: ByteArray): JsonElement = call(
        "PUT",
        path,
        MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", "foto.jpg", bytes.toRequestBody("image/jpeg".toMediaType()))
            .build(),
    )

    /** Para lo que se puede pedir sin haber entrado. */
    suspend fun getOpen(path: String, vararg query: Pair<String, Any?>): JsonObject = send("GET", path, null, null, query) as JsonObject

    /** Baja un archivo sin haber entrado, avisando cuántos bytes lleva. */
    suspend fun download(path: String, vararg query: Pair<String, Any?>, into: OutputStream, onBytes: (Long) -> Unit): Unit = withContext(Dispatchers.IO) {
        val url = root.newBuilder().addPathSegments(path).apply { query.forEach { (k, v) -> addQueryParameter(k, v.toString()) } }.build()
        // Sin tope de tiempo total: con mala señal, trece megas tardan más de un minuto.
        val patient = http.newBuilder().callTimeout(0, TimeUnit.SECONDS).build()
        try {
            patient.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) throw Refused(response.code, detailOf(response.body.string()))
                val source = response.body.byteStream()
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    ensureActive()
                    val count = source.read(buffer)
                    if (count < 0) break
                    into.write(buffer, 0, count)
                    total += count
                    onBytes(total)
                }
            }
        } catch (error: IOException) {
            throw Offline(error)
        }
    }

    fun url(path: String): String = root.newBuilder().addPathSegments(path.trimStart('/')).build().toString()

    /** Un token vigente para quien baja imágenes por su cuenta. */
    suspend fun bearer(): String? = runCatching { validToken() }.getOrNull()

    suspend fun signIn(identifier: String, password: String): JsonObject {
        val pair = send("POST", "auth/login", jsonOf("identifier" to identifier, "password" to password).asBody(), null) as JsonObject
        keep(pair)
        return getObject("auth/me")
    }

    suspend fun signOut() {
        runCatching { post("auth/logout") }
        tokens.clear()
    }

    private suspend fun call(
        method: String,
        path: String,
        body: RequestBody?,
        query: Array<out Pair<String, Any?>> = emptyArray(),
    ): JsonElement {
        val token = validToken()
        return try {
            send(method, path, body, token, query)
        } catch (error: Refused) {
            if (error.status != 401) throw error
            // El servidor ya no reconoce este token aunque la hora diga que sí.
            send(method, path, body, renew(token), query)
        }
    }

    private suspend fun validToken(): String {
        val current = tokens.access
        val fresh = System.currentTimeMillis() < tokens.expiresAt - 30_000
        return if (current != null && fresh) current else renew(current)
    }

    /** Una renovación a la vez: dos en paralelo gastarían dos veces el mismo token. */
    private suspend fun renew(stale: String?): String = refreshing.withLock {
        val now = tokens.access
        if (now != null && now != stale && System.currentTimeMillis() < tokens.expiresAt - 30_000) return now
        val refresh = tokens.refresh ?: over()
        try {
            keep(send("POST", "auth/refresh", jsonOf("refresh_token" to refresh).asBody(), null) as JsonObject)
        } catch (error: Refused) {
            if (error.status in listOf(400, 401, 403, 422)) over() else throw error
        }
        tokens.access ?: over()
    }

    private fun over(): Nothing {
        tokens.clear()
        onSessionOver()
        throw SessionOver()
    }

    private fun keep(pair: JsonObject) {
        tokens.access = pair.str("access_token")
        tokens.refresh = pair.str("refresh_token")
        tokens.expiresAt = System.currentTimeMillis() + (pair.long("expires_in") ?: 600) * 1000
    }

    private suspend fun send(
        method: String,
        path: String,
        body: RequestBody?,
        token: String?,
        query: Array<out Pair<String, Any?>> = emptyArray(),
    ): JsonElement = withContext(Dispatchers.IO) {
        val url = root.newBuilder().addPathSegments(path).apply {
            query.forEach { (k, v) -> if (v != null) addQueryParameter(k, v.toString()) }
        }.build()
        val request = Request.Builder().url(url).method(method, body)
            .apply { if (token != null) header("Authorization", "Bearer $token") }
            .build()
        val (status, text) = try {
            http.newCall(request).execute().use { it.code to it.body.string() }
        } catch (error: IOException) {
            throw Offline(error)
        }
        if (status in 200..299) {
            if (text.isBlank()) JsonNull else JSON.parseToJsonElement(text)
        } else {
            throw Refused(status, detailOf(text))
        }
    }

    private fun detailOf(text: String): String = runCatching {
        when (val detail = parseObject(text)["detail"]) {
            is JsonArray -> detail.filterIsInstance<JsonObject>().joinToString("; ") {
                it.strings("loc").lastOrNull().orEmpty() + ": " + it.str("msg").orEmpty()
            }
            else -> parseObject(text).str("detail").orEmpty()
        }
    }.getOrDefault("")

    private fun JsonElement.asBody(): RequestBody = toString().toRequestBody(JSON_TYPE)

    private companion object {
        val EMPTY = ByteArray(0).toRequestBody(null)
    }
}
