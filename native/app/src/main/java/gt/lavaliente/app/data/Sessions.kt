package gt.lavaliente.app.data

import android.util.Base64
import gt.lavaliente.app.core.Access
import gt.lavaliente.app.data.net.Api
import gt.lavaliente.app.data.net.JSON
import gt.lavaliente.app.data.net.Offline
import gt.lavaliente.app.data.net.Problem
import gt.lavaliente.app.data.net.Refused
import gt.lavaliente.app.data.net.WrongPassword
import gt.lavaliente.app.data.net.str
import gt.lavaliente.app.data.net.strings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

@Serializable
data class Profile(
    val id: String,
    val username: String,
    val fullName: String?,
    val roles: List<String>,
    val granted: List<String>,
    val denied: List<String>,
) {
    val access: Access get() = Access(granted.toSet(), denied.toSet())
    val shownName: String get() = fullName?.takeIf(String::isNotBlank) ?: username
}

sealed interface Session {
    data object Starting : Session

    /** [username]: a quién se le pide entrar. [remembered]: su contraseña está guardada aquí y no hay que escribirla. */
    data class SignedOut(val username: String? = null, val remembered: Boolean = false, val notice: String? = null) : Session
    data class Active(val profile: Profile) : Session
}

/**
 * Quién está usando el teléfono.
 *
 * Una vez adentro, se sigue adentro aunque no haya señal. Si alguien sale y
 * quiere volver a entrar sin internet, se compara contra la huella de la última
 * contraseña que el servidor aceptó en este mismo teléfono, por un mes a lo más.
 *
 * Con «Recordarme» se guarda además la contraseña, cifrada, para volver a entrar
 * con un toque. Es de una sola persona por teléfono, y nunca sale a la pantalla.
 */
class Sessions(private val vault: Vault, private val api: Api) {
    private val state = MutableStateFlow<Session>(Session.Starting)
    val current: StateFlow<Session> = state

    /** Solo en memoria: deja subir los cambios cuando vuelve la señal después de
     *  una entrada sin internet. */
    private var pending: Pair<String, String>? = null

    val profile: Profile? get() = (state.value as? Session.Active)?.profile

    init {
        api.onSessionOver = {
            val username = profile?.username
            if (pending == null) {
                vault.remove(PROFILE)
                val out = signedOut(username)
                state.value = out.copy(notice = "Por seguridad, ${if (out.remembered) "tocá Entrar" else "escribí tu contraseña"} otra vez. No se perdió nada.")
            }
        }
    }

    fun restore() {
        val saved = vault.get(PROFILE)?.let { runCatching { JSON.decodeFromString<Profile>(it) }.getOrNull() }
        state.value = if (saved != null && api.signedIn) Session.Active(saved) else signedOut()
    }

    /** [typed]: la contraseña escrita, o `null` para usar la guardada. [keep]: «Recordarme». */
    suspend fun signIn(identifier: String, typed: String?, keep: Boolean) {
        val name = identifier.trim().lowercase()
        val password = typed ?: kept()?.takeIf { it.name == name }?.password ?: throw Problem("Escribí tu contraseña.")
        val profile = try {
            profileOf(api.signIn(name, password))
        } catch (error: Offline) {
            offline(name, password) ?: throw Problem("Sin internet. La primera vez en este teléfono hay que entrar con señal.")
        } catch (error: Refused) {
            if (error.status == 401) {
                vault.remove(verifierKey(name))
                if (kept()?.let { it.name == name && it.password == password } == true) forget()
                throw WrongPassword()
            }
            throw error
        }
        if (api.signedIn) remember(name, password, profile)
        if (keep) {
            vault.put(KEPT, JSON.encodeToString(Kept.serializer(), Kept(name, profile.username, password)))
        } else if (kept()?.username == profile.username) {
            forget()
        }
        state.value = Session.Active(profile)
    }

    /** Antes de sincronizar: si se entró sin señal, ahora sí se pide la sesión. */
    suspend fun ensureOnline() {
        val (name, password) = pending ?: return
        if (api.signedIn) return
        try {
            val profile = profileOf(api.signIn(name, password))
            remember(name, password, profile)
            state.value = Session.Active(profile)
        } catch (error: Refused) {
            pending = null
            vault.remove(PROFILE, verifierKey(name))
            if (kept()?.name == name) forget()
            state.value = Session.SignedOut(profile?.username ?: name, notice = "La contraseña cambió. Escribí la nueva para seguir.")
            throw error
        }
    }

    /** Los permisos pudieron cambiar desde la última vez que se abrió la app. */
    suspend fun refreshProfile() {
        val fresh = profileOf(api.getObject("auth/me"))
        if (fresh != profile) {
            vault.put(PROFILE, JSON.encodeToString(Profile.serializer(), fresh))
            state.value = Session.Active(fresh)
        }
    }

    suspend fun signOut() {
        pending = null
        vault.remove(PROFILE)
        api.signOut()
        state.value = signedOut()
    }

    /** Dieron de baja el teléfono: se va también la contraseña guardada. */
    suspend fun revoked() {
        forget()
        signOut()
        state.value = Session.SignedOut(notice = "Este teléfono fue dado de baja. Hablá con el administrador.")
    }

    /** Si a quien está adentro se le va a pedir la contraseña al volver. */
    val remembersMe: Boolean get() = profile.let { it != null && kept()?.username == it.username }

    fun forget() = vault.remove(KEPT)

    private fun kept(): Kept? = vault.get(KEPT)?.let { runCatching { JSON.decodeFromString<Kept>(it) }.getOrNull() }

    /** La entrada para [username], o para quien pidió que lo recordaran. */
    private fun signedOut(username: String? = null): Session.SignedOut {
        val kept = kept()?.takeIf { username == null || it.username == username }
        return Session.SignedOut(kept?.name ?: username, remembered = kept != null)
    }

    private suspend fun remember(name: String, password: String, profile: Profile) {
        pending = null
        vault.put(PROFILE, JSON.encodeToString(Profile.serializer(), profile))
        withContext(Dispatchers.Default) {
            val salt = ByteArray(16).also(SecureRandom()::nextBytes)
            val verifier = Verifier(encode(salt), encode(hash(password, salt)), System.currentTimeMillis(), profile)
            vault.put(verifierKey(name), JSON.encodeToString(Verifier.serializer(), verifier))
        }
    }

    private suspend fun offline(name: String, password: String): Profile? = withContext(Dispatchers.Default) {
        val saved = vault.get(verifierKey(name))?.let { runCatching { JSON.decodeFromString<Verifier>(it) }.getOrNull() }
            ?: return@withContext null
        if (System.currentTimeMillis() - saved.at > OFFLINE_DAYS * 86_400_000L) return@withContext null
        val same = MessageDigest.isEqual(hash(password, decode(saved.salt)), decode(saved.hash))
        if (!same) throw WrongPassword()
        pending = name to password
        saved.profile
    }

    private fun hash(password: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(password.toCharArray(), salt, 100_000, 256)).encoded

    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun decode(text: String) = Base64.decode(text, Base64.NO_WRAP)

    @Serializable
    private data class Verifier(val salt: String, val hash: String, val at: Long, val profile: Profile)

    /** [name]: como lo escribió al entrar, que puede no ser su [username]. */
    @Serializable
    private data class Kept(val name: String, val username: String, val password: String)

    private companion object {
        const val PROFILE = "profile"
        const val KEPT = "remembered"
        const val OFFLINE_DAYS = 30
        fun verifierKey(name: String) = "offline_$name"
        fun profileOf(json: JsonObject) = Profile(
            id = json.str("id")!!,
            username = json.str("username")!!,
            fullName = json.str("full_name"),
            roles = json.strings("roles"),
            granted = json.strings("permissions"),
            denied = json.strings("denied_permissions"),
        )
    }
}
