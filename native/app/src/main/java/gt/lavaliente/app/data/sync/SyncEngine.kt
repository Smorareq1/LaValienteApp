package gt.lavaliente.app.data.sync

import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.data.Session
import gt.lavaliente.app.data.Sessions
import gt.lavaliente.app.data.db.AppDb
import gt.lavaliente.app.data.db.Outbox
import gt.lavaliente.app.data.net.Api
import gt.lavaliente.app.data.net.Offline
import gt.lavaliente.app.data.net.Refused
import gt.lavaliente.app.data.net.SessionOver
import gt.lavaliente.app.data.net.bool
import gt.lavaliente.app.data.net.int
import gt.lavaliente.app.data.net.jsonOf
import gt.lavaliente.app.data.net.list
import gt.lavaliente.app.data.net.long
import gt.lavaliente.app.data.net.obj
import gt.lavaliente.app.data.net.parseObject
import gt.lavaliente.app.data.net.str
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlin.random.Random

/** Quién es este teléfono para el servidor. */
class DeviceInfo(val id: String, val name: String, val appVersion: String)

enum class Trouble { OFFLINE, SERVER, REVOKED }

data class SyncStatus(
    val running: Boolean = false,
    /** `false` hasta la primera bajada completa: sin catálogo no hay qué mostrar. */
    val ready: Boolean = false,
    val lastOk: Long? = null,
    val trouble: Trouble? = null,
    val received: Int = 0,
)

/** Qué operaciones pueden salir ahora, y cuáles esperan a otra. */
object Dispatch {
    const val BATCH = 50

    /**
     * En orden de captura, saltándose las que todavía no pueden salir.
     *
     * Lo que está detenido (la ventana de Deshacer, un rechazo sin resolver)
     * detiene solo a su propia boleta y a lo que dependa de ella. El resto del
     * mostrador sigue subiendo.
     */
    fun next(queue: List<Outbox>, now: Long): List<Outbox> {
        val waiting = HashSet<String>()
        val batch = ArrayList<Outbox>()
        for (op in queue) {
            val mustWait = op.state != "queued" || op.notBefore > now || op.rootId in waiting || op.dependsOn in waiting
            if (mustWait) {
                waiting += op.rootId
            } else if (batch.size < BATCH) {
                batch += op
            } else {
                waiting += op.rootId
            }
        }
        return batch
    }

    fun toWire(batch: List<Outbox>): List<JsonObject> {
        val seen = HashSet<String>()
        return batch.map { op ->
            // La segunda edición de la misma fila en el mismo envío se hizo sobre
            // la primera: declararle una versión sería un conflicto con uno mismo.
            val base = if (seen.add(op.entityId)) op.baseVersion?.takeIf { it > 0 } else null
            jsonOf(
                "op_id" to op.opId,
                "seq" to op.seq,
                "entity" to op.entity,
                "op_type" to op.opType,
                "entity_id" to op.entityId,
                "base_version" to base,
                "payload" to parseObject(op.payload),
                "client_ts" to Days.isoInstant(op.clientTs),
            )
        }
    }
}

/**
 * Sube lo que se hizo aquí y baja lo que hicieron los demás.
 *
 * Trabaja solo: al abrir la app, al volver la señal, después de cada cambio y
 * cada par de minutos mientras la app está a la vista. Nadie tiene que acordarse
 * de sincronizar.
 */
class SyncEngine(
    private val db: AppDb,
    private val api: Api,
    private val sessions: Sessions,
    private val store: Store,
    private val device: DeviceInfo,
) {
    private val writer = store.writer
    private val pokes = Channel<Unit>(Channel.CONFLATED)
    private val cycle = Mutex()
    private val state = MutableStateFlow(SyncStatus())
    val status: StateFlow<SyncStatus> = state

    val foreground = MutableStateFlow(false)
    private var failures = 0

    /** Hay algo que hacer. Se puede llamar las veces que sea. */
    fun poke() {
        pokes.trySend(Unit)
    }

    /** Lo que ya se sabía al cerrar la app. Va antes de mostrar nada: si no, cada arranque parece el primero. */
    suspend fun recall() {
        state.update { it.copy(ready = db.outbox().value(READY) != null, lastOk = db.outbox().value(LAST_OK)?.toLongOrNull()) }
    }

    fun start(scope: CoroutineScope) {
        scope.launch {
            while (true) {
                val wait = nextWait()
                if (wait == null) pokes.receive() else withTimeoutOrNull(wait) { pokes.receive() }
                delay(DEBOUNCE)
                if (sessions.current.value is Session.Active) runOnce() else sessions.current.first { it is Session.Active }.also { poke() }
            }
        }
    }

    /** Cuánto esperar sin que nadie llame. `null`: hasta que llamen. */
    private suspend fun nextWait(): Long? {
        val undoing = db.outbox().list().filter { it.state == "queued" && it.notBefore > 0 }.minOfOrNull { it.notBefore }
        if (undoing != null && failures == 0) return (undoing - System.currentTimeMillis()).coerceAtLeast(50)
        if (!foreground.value) return null
        if (failures > 0) {
            val base = (5_000L shl (failures - 1).coerceAtMost(6)).coerceAtMost(300_000)
            return (base * Random.nextDouble(0.75, 1.25)).toLong()
        }
        return PERIOD
    }

    /** Un ciclo completo. `true` si todo quedó al día. */
    suspend fun runOnce(): Boolean = cycle.withLock {
        if (sessions.current.value !is Session.Active) return false
        state.update { it.copy(running = true) }
        val trouble = try {
            sessions.ensureOnline()
            register()
            while (push()) Unit
            pull()
            val now = System.currentTimeMillis()
            db.outbox().put(LAST_OK, "$now")
            state.update { it.copy(lastOk = now, ready = true) }
            null
        } catch (error: CancellationException) {
            throw error
        } catch (error: Offline) {
            Trouble.OFFLINE
        } catch (error: SessionOver) {
            null
        } catch (error: Wiped) {
            Trouble.REVOKED
        } catch (error: Refused) {
            if (error.detail.contains("revoked")) Trouble.REVOKED else Trouble.SERVER
        } catch (error: Exception) {
            android.util.Log.e("Sync", "Ciclo fallido", error)
            Trouble.SERVER
        } finally {
            state.update { it.copy(running = false) }
        }
        failures = if (trouble == null) 0 else failures + 1
        state.update { it.copy(trouble = trouble) }
        trouble == null
    }

    private suspend fun register() {
        val who = "${sessions.profile?.id}/${device.appVersion}"
        if (db.outbox().value(DEVICE) == who) return
        api.post(
            "sync/devices",
            jsonOf("id" to device.id, "name" to device.name, "platform" to "android", "app_version" to device.appVersion),
        )
        db.outbox().put(DEVICE, who)
    }

    // -- subir -------------------------------------------------------------

    private suspend fun push(): Boolean {
        val batch = Dispatch.next(db.outbox().list(), System.currentTimeMillis())
        if (batch.isEmpty()) return false
        store.inFlight = batch.mapTo(HashSet()) { it.seq }
        val answer = try {
            api.post("sync/push", jsonOf("device_id" to device.id, "operations" to Dispatch.toWire(batch))) as JsonObject
        } finally {
            store.inFlight = emptySet()
        }
        obeyDirective(answer)
        val results = answer.list("results").associateBy { it.str("op_id") }
        db.withTransaction {
            val sql = db.openHelper.writableDatabase
            val refused = HashSet<String>()
            for (op in batch) {
                val result = results[op.opId] ?: continue
                when (result.str("status")) {
                    "applied", "already_applied" -> settle(sql, op, result)
                    else -> {
                        val follower = op.rootId in refused || op.dependsOn in refused
                        refused += op.rootId
                        if (follower) {
                            // Lo rechazaron porque lo anterior no pasó. No es otro
                            // problema: vuelve a la fila, con otro id porque el
                            // servidor ya recuerda este como rechazado.
                            sql.execSQL("UPDATE outbox SET opId = ? WHERE seq = ?", arrayOf<Any?>(newId(), op.seq))
                        } else {
                            sql.execSQL(
                                "UPDATE outbox SET state = 'stuck', conflict = ?, reason = ? WHERE seq = ?",
                                arrayOf<Any?>(if (result.str("status") == "conflict") 1L else 0L, result.str("reason"), op.seq),
                            )
                        }
                    }
                }
            }
            release(sql)
        }
        return true
    }

    /** El servidor aceptó: se queda su versión de la fila y la operación se va. */
    private fun settle(sql: SupportSQLiteDatabase, op: Outbox, result: JsonObject) {
        sql.execSQL("DELETE FROM outbox WHERE seq = ?", arrayOf<Any?>(op.seq))
        val table = tableOf(op.entity)
        val version = result.int("server_version") ?: return
        val stillEditing = sql.query("SELECT 1 FROM outbox WHERE entityId = ? LIMIT 1", arrayOf<Any?>(op.entityId)).use { it.moveToFirst() }
        if (stillEditing) {
            // Lo que falta por subir se hizo encima de esto: hereda la versión.
            sql.execSQL("UPDATE outbox SET baseVersion = ? WHERE entityId = ? AND baseVersion IS NOT NULL", arrayOf<Any?>(version, op.entityId))
            sql.execSQL("UPDATE `$table` SET version = ? WHERE id = ?", arrayOf<Any?>(version, op.entityId))
            return
        }
        if (op.opType == "void") return
        val data = result.obj("server_data") ?: return
        writer.apply(sql, op.entity, op.entityId, version, deleted = false, data)
    }

    // -- bajar -------------------------------------------------------------

    private suspend fun pull() {
        var received = 0
        // Desde cero, lo que mande el servidor es todo lo que hay.
        val seen = if (db.outbox().value(CURSOR) == null) HashMap<String, HashSet<String>>() else null
        while (true) {
            val cursor = db.outbox().value(CURSOR)?.toLongOrNull() ?: 0
            val page = api.getObject("sync/pull", "device_id" to device.id, "cursor" to cursor, "page_size" to 500)
            obeyDirective(page)
            val changes = page.list("changes")
            db.withTransaction {
                val sql = db.openHelper.writableDatabase
                release(sql)
                val busy = busyRoots(sql)
                for (change in changes) take(sql, change, busy, seen)
                sql.execSQL("INSERT OR REPLACE INTO kv(`key`, value) VALUES(?, ?)", arrayOf<Any?>(CURSOR, "${page.long("next_cursor") ?: cursor}"))
            }
            received += changes.size
            state.update { it.copy(received = received) }
            if (!page.bool("has_more")) break
        }
        if (seen != null) {
            db.withTransaction {
                val sql = db.openHelper.writableDatabase
                val needed = sql.query("SELECT DISTINCT dependsOn FROM outbox WHERE dependsOn IS NOT NULL")
                    .use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }
                writer.sweep(sql, seen, busyRoots(sql) + needed)
            }
        }
        if (db.outbox().value(READY) == null) db.outbox().put(READY, "1")
        state.update { it.copy(received = 0) }
    }

    private fun take(sql: SupportSQLiteDatabase, change: JsonObject, busy: Set<String>, seen: HashMap<String, HashSet<String>>?) {
        val entity = change.str("entity") ?: return
        val id = change.str("id") ?: return
        val data = change.obj("data") ?: return
        val version = change.int("version") ?: 1
        val deleted = change.bool("deleted")
        if (!writer.knows(sql, entity)) return
        if (!deleted) seen?.getOrPut(tableOf(entity)) { HashSet() }?.add(id)
        val root = writer.rootOf(entity, id, data)
        if (root in busy) {
            sql.execSQL(
                "INSERT OR REPLACE INTO deferred_change(entity, id, rootId, version, deleted, data) VALUES (?, ?, ?, ?, ?, ?)",
                arrayOf<Any?>(entity, id, root, version, if (deleted) 1L else 0L, data.toString()),
            )
        } else {
            writer.apply(sql, entity, id, version, deleted, data, whole = seen != null)
        }
    }

    private fun busyRoots(sql: SupportSQLiteDatabase): Set<String> =
        sql.query("SELECT DISTINCT rootId FROM outbox").use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }

    /** Lo que llegó de otros mientras aquí se trabajaba en la misma boleta. */
    private fun release(sql: SupportSQLiteDatabase) {
        val free = "rootId NOT IN (SELECT rootId FROM outbox)"
        sql.query("SELECT entity, id, version, deleted, data FROM deferred_change WHERE $free").use { c ->
            while (c.moveToNext()) {
                writer.apply(sql, c.getString(0), c.getString(1), c.getInt(2), c.getInt(3) == 1, parseObject(c.getString(4)))
            }
        }
        sql.execSQL("DELETE FROM deferred_change WHERE $free")
    }

    // -- lo que necesita una decisión ---------------------------------------

    /** Volver a intentarlo. Con un id nuevo: el anterior ya tiene respuesta. */
    suspend fun retry(op: Outbox) {
        db.withTransaction {
            db.openHelper.writableDatabase.execSQL(
                "UPDATE outbox SET opId = ?, state = 'queued', conflict = 0, reason = NULL, baseVersion = NULL WHERE seq = ?",
                arrayOf<Any?>(newId(), op.seq),
            )
        }
        poke()
    }

    /** Dejar lo que dice el sistema y olvidar lo que se hizo aquí. */
    suspend fun discard(op: Outbox) {
        cycle.withLock {
            db.withTransaction {
                val sql = db.openHelper.writableDatabase
                val roots = mutableListOf(op.rootId)
                // Lo que se capturó encima de esto se va con esto.
                sql.query("SELECT DISTINCT rootId FROM outbox WHERE dependsOn = ?", arrayOf<Any?>(op.rootId)).use { c ->
                    while (c.moveToNext()) roots += c.getString(0)
                }
                for (root in roots) {
                    sql.execSQL("DELETE FROM outbox WHERE rootId = ?", arrayOf<Any?>(root))
                    for (table in listOf("order_garment", "order_charge", "order_discount", "order_payment")) {
                        sql.execSQL("DELETE FROM `$table` WHERE orderId = ?", arrayOf<Any?>(root))
                    }
                    sql.execSQL("DELETE FROM supply_sale_item WHERE saleId = ?", arrayOf<Any?>(root))
                    for (table in listOf("orders", "customer", "supply_sale", "expense", "attendance_record")) {
                        sql.execSQL("DELETE FROM `$table` WHERE id = ?", arrayOf<Any?>(root))
                    }
                }
                release(sql)
                // Se baja todo de nuevo: es la forma segura de recuperar la versión
                // del servidor completa, con sus prendas, cobros y pagos.
                sql.execSQL("DELETE FROM kv WHERE `key` = ?", arrayOf<Any?>(CURSOR))
            }
        }
        poke()
    }

    /** Bajar todo otra vez, desde Ajustes, si algo se ve raro. Queda igual que el servidor, más lo que falte por subir. */
    suspend fun downloadAgain(): Boolean {
        cycle.withLock { db.outbox().forget(CURSOR) }
        return runOnce()
    }

    private suspend fun obeyDirective(answer: JsonObject) {
        if (answer.str("device_directive") != "wipe") return
        db.withTransaction {
            val sql = db.openHelper.writableDatabase
            val tables = sql.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'room_%' AND name != 'android_metadata'")
                .use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
            tables.forEach { sql.execSQL("DELETE FROM `$it`") }
        }
        state.value = SyncStatus(trouble = Trouble.REVOKED)
        sessions.revoked()
        throw Wiped()
    }

    private class Wiped : Exception()

    private companion object {
        const val CURSOR = "cursor"
        const val READY = "ready"
        const val DEVICE = "device"
        const val LAST_OK = "last_ok"
        const val DEBOUNCE = 250L
        const val PERIOD = 120_000L
    }
}
