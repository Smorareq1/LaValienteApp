package gt.lavaliente.app.data

import android.app.Application
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import gt.lavaliente.app.BuildConfig
import gt.lavaliente.app.data.net.Api
import gt.lavaliente.app.data.net.Offline
import gt.lavaliente.app.data.net.Problem
import gt.lavaliente.app.data.net.Refused
import gt.lavaliente.app.data.net.friendly
import gt.lavaliente.app.data.net.long
import gt.lavaliente.app.data.net.parseObject
import gt.lavaliente.app.data.net.str
import java.io.File
import java.security.DigestOutputStream
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

/** Una versión publicada en el servidor. */
data class Release(val packageName: String, val code: Long, val name: String, val notes: String?, val size: Long, val sha256: String) {
    /** Si le sirve a esta instalación: la misma app, y más nueva. */
    fun isFor(packageName: String, code: Int): Boolean = this.packageName == packageName && this.code > code

    companion object {
        fun of(json: JsonObject): Release? {
            return Release(
                packageName = json.str("package") ?: return null,
                code = json.long("version_code") ?: return null,
                name = json.str("version_name") ?: return null,
                notes = json.str("notes"),
                size = json.long("size") ?: return null,
                sha256 = json.str("sha256") ?: return null,
            )
        }
    }
}

/**
 * La app se actualiza desde el servidor del negocio, sin cable ni Play Store.
 *
 * Aquí se busca, se baja y se revisa; instalar lo hace Android, que además solo
 * acepta un archivo firmado con la misma llave que la app que ya está puesta.
 */
class Updates(private val app: Application, private val api: Api, private val prefs: Prefs, private val scope: CoroutineScope) {
    sealed interface Step {
        data object Idle : Step

        /** Android pide autorizar una vez que esta app instale. */
        data object NeedsPermission : Step
        data class Downloading(val part: Float) : Step
        data class Failed(val text: String) : Step
    }

    private val offered = MutableStateFlow(remembered())
    private val current = MutableStateFlow<Step>(Step.Idle)
    private val folder get() = File(app.cacheDir, "version")
    private var checkedAt = 0L
    private var job: Job? = null

    /** La versión nueva, si hay una. */
    val available: StateFlow<Release?> = offered
    val step: StateFlow<Step> = current

    /** Al abrir. Dice si esta es la primera vez que se abre con una versión nueva. */
    fun settle(): Boolean {
        val before = prefs.lastVersion
        prefs.lastVersion = BuildConfig.VERSION_CODE
        if (offered.value == null) {
            prefs.release = null
            folder.deleteRecursively()
        }
        return before in 1..<BuildConfig.VERSION_CODE
    }

    /** Pregunta al servidor. `null`: ya se tiene la última. */
    suspend fun check(): Release? {
        val json = try {
            api.getOpen("app/releases/latest", "package" to app.packageName)
        } catch (error: Refused) {
            if (error.status == 404) null else throw error
        }
        val found = json?.let(Release::of)?.takeIf { it.isFor(app.packageName, BuildConfig.VERSION_CODE) }
        prefs.release = if (found == null) null else json.toString()
        checkedAt = SystemClock.elapsedRealtime()
        offered.value = found
        return found
    }

    /** De vez en cuando y sin molestar: si no se puede, se intenta otro día. */
    suspend fun checkQuietly() {
        if (checkedAt != 0L && SystemClock.elapsedRealtime() - checkedAt < 30 * 60_000L) return
        try {
            check()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.i("Updates", "No se pudo buscar una versión nueva: ${error.message}")
        }
    }

    /** Lo que hace el botón «Actualizar», de principio a fin. */
    fun start() {
        val release = offered.value ?: return
        if (job?.isActive == true) return
        if (!app.packageManager.canRequestPackageInstalls()) {
            current.value = Step.NeedsPermission
            return
        }
        prefs.updateWantedAt = 0
        job = scope.launch {
            try {
                install(fetch(release))
                current.value = Step.Idle
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w("Updates", "No se pudo actualizar.", error)
                current.value = Step.Failed(if (error is Offline) "Se cortó la señal. Intentá otra vez." else error.friendly())
            }
        }
    }

    /** Se fue a dar el permiso. Algunos teléfonos cierran la app al darlo. */
    fun goingForPermission() {
        prefs.updateWantedAt = System.currentTimeMillis()
    }

    /** Volvió a la app: si ya dio el permiso, se sigue sin que tenga que tocar nada. */
    fun back() {
        val wanted = System.currentTimeMillis() - prefs.updateWantedAt < 5 * 60_000L
        if (wanted && app.packageManager.canRequestPackageInstalls()) start()
    }

    fun forget() {
        prefs.updateWantedAt = 0
        current.value = Step.Idle
    }

    private suspend fun fetch(release: Release): File = withContext(Dispatchers.IO) {
        val ready = File(folder, "${release.sha256.take(16)}.apk")
        if (ready.length() == release.size) return@withContext ready
        folder.deleteRecursively()
        folder.mkdirs()
        // Android necesita otro tanto para instalarla.
        if (folder.usableSpace < release.size * 3) throw Problem("Falta espacio en el teléfono. Borrá fotos o videos y volvé a intentar.")
        val partial = File(folder, "bajando")
        val digest = MessageDigest.getInstance("SHA-256")
        current.value = Step.Downloading(0f)
        DigestOutputStream(partial.outputStream(), digest).use { out ->
            api.download("app/releases/latest/apk", "package" to release.packageName, into = out) {
                current.value = Step.Downloading((it.toFloat() / release.size).coerceIn(0f, 1f))
            }
        }
        val got = digest.digest().joinToString("") { "%02x".format(it) }
        if (got != release.sha256) {
            // Publicaron otra mientras bajaba, o llegó dañada. Se pregunta de nuevo.
            partial.delete()
            check()
            throw Problem("La descarga no llegó completa. Intentá otra vez.")
        }
        if (!isOurs(partial)) {
            partial.delete()
            throw Problem("Ese archivo no es una versión de La Valiente. No se instaló nada.")
        }
        if (!partial.renameTo(ready)) throw Problem("No se pudo guardar la descarga. Intentá otra vez.")
        ready
    }

    /** Android también lo revisa, pero su mensaje no se entiende. */
    private fun isOurs(file: File): Boolean {
        val packages = app.packageManager
        val signing = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else 0
        val new = packages.getPackageArchiveInfo(file.path, signing) ?: return false
        if (new.packageName != app.packageName || PackageInfoCompat.getLongVersionCode(new) <= BuildConfig.VERSION_CODE) return false
        val theirs = signers(new) ?: return true
        return theirs == signers(packages.getPackageInfo(app.packageName, signing))
    }

    private fun signers(info: PackageInfo): Set<String>? {
        if (Build.VERSION.SDK_INT < 28) return null
        return info.signingInfo?.apkContentsSigners?.mapTo(HashSet()) { it.toCharsString() }
    }

    private fun install(file: File) {
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.archivos", file)
        app.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }

    private fun remembered(): Release? =
        prefs.release?.let { runCatching { Release.of(parseObject(it)) }.getOrNull() }?.takeIf { it.isFor(app.packageName, BuildConfig.VERSION_CODE) }
}
