package gt.lavaliente.app.data.sync

import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.data.db.AppDb
import gt.lavaliente.app.data.db.Outbox
import kotlinx.serialization.json.JsonObject
import java.util.UUID
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

fun newId(): String = UUID.randomUUID().toString()

/** Lo que hace falta para dar marcha atrás al último cambio. */
class UndoToken internal constructor(
    internal val before: List<Triple<String, String, Map<String, Any?>?>>,
    internal val ops: List<String>,
)

class Written<T>(val value: T, val undo: UndoToken?)

/**
 * La única puerta para cambiar algo desde el teléfono.
 *
 * Cada acción escribe en la misma transacción lo que se ve en pantalla y la
 * operación que hay que subir: nunca una sin la otra. La pantalla cambia al
 * instante, con señal o sin ella, y la subida va por su cuenta.
 *
 * Una acción que se puede deshacer espera unos segundos antes de salir. Mientras
 * tanto basta con devolver las filas a como estaban y borrar la operación, sin
 * que el servidor se entere de nada.
 */
class Store(private val db: AppDb, val writer: FeedWriter, private val onWrite: () -> Unit = {}) {

    inner class Tx internal constructor(internal val sql: SupportSQLiteDatabase, val now: Long, private val undoable: Boolean) {
        internal val before = LinkedHashMap<Pair<String, String>, Map<String, Any?>?>()
        internal val ops = ArrayList<String>()

        fun row(table: String, id: String): Map<String, Any?>? = writer.row(sql, table, id)

        /** Crea la fila o cambia solo las columnas que se nombran. */
        fun put(table: String, id: String, vararg values: Pair<String, Any?>) {
            val current = remember(table, id)
            val changes = values.associate { (k, v) -> k to plain(v) }
            if (current == null) {
                writer.upsert(sql, table, linkedMapOf<String, Any?>("id" to id, "version" to 0L) + changes)
            } else if (changes.isNotEmpty()) {
                sql.execSQL(
                    "UPDATE `$table` SET ${changes.keys.joinToString(", ") { "`$it` = ?" }} WHERE id = ?",
                    (changes.values + id).toTypedArray(),
                )
            }
        }

        fun delete(table: String, id: String) {
            remember(table, id)
            sql.execSQL("DELETE FROM `$table` WHERE id = ?", arrayOf<Any?>(id))
        }

        fun deleteWhere(table: String, column: String, value: String) {
            val ids = sql.query("SELECT id FROM `$table` WHERE `$column` = ?", arrayOf<Any?>(value)).use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0)) }
            }
            ids.forEach { delete(table, it) }
        }

        /** La operación que lleva este cambio al servidor. */
        fun op(
            entity: String,
            type: String,
            id: String,
            payload: JsonObject,
            title: String,
            root: String = id,
            dependsOn: String? = null,
            versioned: Boolean = false,
        ) {
            val opId = newId()
            // Una fila que el servidor aún no conoce no tiene versión que declarar.
            val base = if (versioned) (row(tableOf(entity), id)?.get("version") as Long?)?.toInt()?.takeIf { it > 0 } else null
            sql.execSQL(
                "INSERT INTO outbox(opId, entity, opType, entityId, rootId, dependsOn, baseVersion, payload, clientTs, " +
                    "notBefore, state, conflict, reason, title) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'queued', 0, NULL, ?)",
                arrayOf<Any?>(
                    opId, entity, type, id, root, dependsOn, base, payload.toString(), now,
                    if (undoable) now + UNDO_WINDOW + UNDO_MARGIN else 0L, title,
                ),
            )
            ops += opId
        }

        /** El cambio de esta fila que el servidor no aceptó, si hay uno. */
        fun stuckOp(entity: String, id: String, vararg types: String): Outbox? = sql.query(
            "SELECT seq, opId, opType, payload FROM outbox WHERE entity = ? AND entityId = ? AND state = 'stuck' " +
                "AND opType IN (${types.joinToString(", ") { "'$it'" }}) ORDER BY seq LIMIT 1",
            arrayOf<Any?>(entity, id),
        ).use { c ->
            if (!c.moveToFirst()) {
                null
            } else {
                Outbox(
                    seq = c.getLong(0), opId = c.getString(1), entity = entity, opType = c.getString(2), entityId = id, rootId = id,
                    dependsOn = null, baseVersion = null, payload = c.getString(3), clientTs = 0, notBefore = 0,
                    state = "stuck", title = "",
                )
            }
        }

        /** Arregla la operación rechazada en su lugar, en vez de apilar otra detrás
         *  de una que nunca va a pasar. */
        fun rewriteOp(op: Outbox, payload: JsonObject) {
            sql.execSQL(
                "UPDATE outbox SET opId = ?, payload = ?, state = 'queued', conflict = 0, reason = NULL, baseVersion = NULL WHERE seq = ?",
                arrayOf<Any?>(newId(), payload.toString(), op.seq),
            )
        }

        private fun remember(table: String, id: String): Map<String, Any?>? {
            val current = row(table, id)
            before.getOrPut(table to id) { current }
            return current
        }

        private fun plain(value: Any?): Any? = when (value) {
            is Boolean -> if (value) 1L else 0L
            is Int -> value.toLong()
            else -> value
        }
    }

    /** Las operaciones que van viajando ahora mismo: esas ya no se pueden tocar. */
    @Volatile var inFlight: Set<Long> = emptySet()

    /** Se guarda entero, con su aviso para subirlo, aunque quien lo pidió ya no esté. */
    suspend fun <T> write(undoable: Boolean = false, block: Tx.() -> T): Written<T> = withContext(NonCancellable) {
        val now = System.currentTimeMillis()
        val (value, token) = db.withTransaction {
            val tx = Tx(db.openHelper.writableDatabase, now, undoable)
            val value = tx.block()
            value to UndoToken(tx.before.map { (key, row) -> Triple(key.first, key.second, row) }, tx.ops.toList())
        }
        onWrite()
        Written(value, token.takeIf { undoable })
    }

    /** `false` si ya se había enviado y no queda más que corregirlo a mano. */
    suspend fun undo(token: UndoToken): Boolean {
        val now = System.currentTimeMillis()
        val done = db.withTransaction {
            val sql = db.openHelper.writableDatabase
            val waiting = token.ops.count { op ->
                sql.query("SELECT 1 FROM outbox WHERE opId = ? AND state = 'queued' AND notBefore > ?", arrayOf<Any?>(op, now))
                    .use { it.moveToFirst() }
            }
            if (waiting < token.ops.size) return@withTransaction false
            token.ops.forEach { sql.execSQL("DELETE FROM outbox WHERE opId = ?", arrayOf<Any?>(it)) }
            for ((table, id, row) in token.before.asReversed()) {
                if (row == null) {
                    sql.execSQL("DELETE FROM `$table` WHERE id = ?", arrayOf<Any?>(id))
                } else {
                    writer.upsert(sql, table, row)
                }
            }
            true
        }
        onWrite()
        return done
    }

    companion object {
        const val UNDO_WINDOW = 8_000L

        /** La barra se va antes de que la operación salga, nunca después. */
        const val UNDO_MARGIN = 1_500L

        fun isoNow(now: Long): String = Days.isoInstant(now)
    }
}
