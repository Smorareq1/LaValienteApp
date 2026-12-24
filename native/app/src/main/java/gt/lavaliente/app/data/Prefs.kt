package gt.lavaliente.app.data

import android.content.Context
import androidx.core.content.edit
import gt.lavaliente.app.data.sync.newId

/** Preferencias del teléfono. Nada secreto: eso va en [Vault]. */
class Prefs(context: Context) {
    private val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)

    /** Cómo se identifica este teléfono ante el servidor, para siempre. */
    val deviceId: String
        get() = prefs.getString("device_id", null) ?: newId().also { id -> prefs.edit(commit = true) { putString("device_id", id) } }

    /** La boleta que se quedó a medias, si la app se cerró sin guardarla. */
    var draft: String?
        get() = prefs.getString("draft", null)
        set(value) = prefs.edit { putString("draft", value) }

    /** Con cuánto cambio amanece el cajón. Suele ser lo mismo todos los días. */
    var drawerFund: Long
        get() = prefs.getLong("fondo", 0)
        set(value) = prefs.edit { putLong("fondo", value) }

    /** El lugar de cada prenda al recibir ropa. Ver [GarmentOrder]. */
    var garmentOrder: String?
        get() = prefs.getString("orden_prendas", null)
        set(value) = prefs.edit { putString("orden_prendas", value) }

    /** La última versión que ofreció el servidor, para avisar aunque no haya señal. */
    var release: String?
        get() = prefs.getString("version_nueva", null)
        set(value) = prefs.edit { putString("version_nueva", value) }

    /** Cuándo se tocó «Actualizar», por si Android cierra la app al dar el permiso. */
    var updateWantedAt: Long
        get() = prefs.getLong("actualizar", 0)
        set(value) = prefs.edit(commit = true) { putLong("actualizar", value) }

    /** Con qué versión se abrió la última vez. */
    var lastVersion: Int
        get() = prefs.getInt("version_vista", 0)
        set(value) = prefs.edit { putInt("version_vista", value) }

    /** Boletas a las que ya se les avisó que su ropa está lista: id → cuándo. */
    fun notifiedAt(ticketId: String): Long? = prefs.getLong("aviso_$ticketId", 0).takeIf { it > 0 }
    fun markNotified(ticketId: String) {
        val now = System.currentTimeMillis()
        val old = prefs.all.filter { (key, at) -> key.startsWith("aviso_") && at is Long && now - at > 180 * 86_400_000L }.keys
        prefs.edit {
            old.forEach(::remove)
            putLong("aviso_$ticketId", now)
        }
    }
}
