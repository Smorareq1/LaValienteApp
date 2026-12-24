package gt.lavaliente.app.data.sync

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.Fixed2
import gt.lavaliente.app.core.digits
import gt.lavaliente.app.core.normalized
import gt.lavaliente.app.data.net.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** La tabla local de una entidad del feed. `order` es palabra reservada en SQL. */
fun tableOf(entity: String): String = if (entity == "order") "orders" else entity

fun camel(snake: String): String = snake.split('_').joinToString("") { it.replaceFirstChar(Char::uppercase) }
    .replaceFirstChar(Char::lowercase)

/**
 * Un valor del feed como lo guarda su columna.
 *
 * El tipo sale de la columna y de la forma del valor, y así ninguna entidad
 * necesita código propio: texto numérico en una columna entera es dinero o una
 * cantidad (`"75.00"` → `7500`), texto con hora es un momento.
 */
fun columnValue(value: JsonElement?, integer: Boolean): Any? = when (value) {
    null, JsonNull -> null
    is JsonPrimitive -> when {
        value.booleanOrNull != null && !value.isString -> if (value.booleanOrNull == true) 1L else 0L
        !integer -> value.content
        !value.isString -> value.longOrNull ?: Fixed2.parse(value.content)
        'T' in value.content -> Days.parseInstant(value.content)
        else -> Fixed2.parse(value.content)
    }
    is JsonArray, is JsonObject -> value.toString()
}

/** Escribe en el espejo lo que baja del servidor. Siempre dentro de una transacción. */
class FeedWriter {
    /** Por tabla: columna → si es entera. */
    private val schema = HashMap<String, Map<String, Boolean>>()

    fun columns(sql: SupportSQLiteDatabase, table: String): Map<String, Boolean> = schema.getOrPut(table) {
        sql.query("PRAGMA table_info(`$table`)").use { c ->
            buildMap { while (c.moveToNext()) put(c.getString(1), c.getString(2) == "INTEGER") }
        }
    }

    fun knows(sql: SupportSQLiteDatabase, entity: String): Boolean = columns(sql, tableOf(entity)).isNotEmpty()

    /** A qué boleta, venta o persona pertenece una fila. */
    fun rootOf(entity: String, id: String, data: JsonObject): String = when (entity) {
        "order_garment", "order_charge", "order_discount", "order_payment" -> data.str("order_id") ?: id
        "supply_sale_item" -> data.str("sale_id") ?: id
        else -> id
    }

    /** [whole]: se está bajando todo desde cero y vale lo del servidor, aunque su versión sea menor (se restauró una copia). */
    fun apply(sql: SupportSQLiteDatabase, entity: String, id: String, version: Int, deleted: Boolean, data: JsonObject, whole: Boolean = false) {
        val table = tableOf(entity)
        val columns = columns(sql, table)
        if (columns.isEmpty()) return // una entidad que esta versión no conoce
        if (deleted) {
            sql.execSQL("DELETE FROM `$table` WHERE id = ?", arrayOf<Any?>(id))
            return
        }
        if (!whole && version < (currentVersion(sql, table, id) ?: 0)) return

        // Las líneas capturadas aquí nacieron sin id del servidor. Cuando llegan
        // las suyas, las de aquí ya cumplieron y se retiran.
        when (entity) {
            "order_garment", "order_charge", "order_discount" ->
                sql.execSQL("DELETE FROM `$table` WHERE orderId = ? AND version = 0", arrayOf<Any?>(data.str("order_id")))
            "supply_sale_item" ->
                sql.execSQL("DELETE FROM `$table` WHERE saleId = ? AND version = 0", arrayOf<Any?>(data.str("sale_id")))
        }

        val row = LinkedHashMap<String, Any?>()
        for ((field, value) in data) {
            val column = camel(field)
            val integer = columns[column] ?: continue // un campo más nuevo que esta app
            row[column] = columnValue(value, integer)
        }
        row["id"] = id
        row["version"] = version.toLong()
        if (entity == "customer") {
            row["searchKey"] = searchKey(data.str("full_name").orEmpty(), data.str("phone"))
        }
        upsert(sql, table, row)
    }

    /**
     * Quita lo que el servidor ya no tiene, después de bajarlo todo desde cero.
     *
     * Lo que nació aquí y no ha subido (`version = 0`) y lo que tiene algo por
     * subir se queda como está.
     */
    fun sweep(sql: SupportSQLiteDatabase, seen: Map<String, Set<String>>, busy: Set<String>) {
        val tables = sql.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        for (table in tables - LOCAL_ONLY) {
            val columns = columns(sql, table)
            if ("id" !in columns || "version" !in columns) continue
            val root = when (table) {
                "order_garment", "order_charge", "order_discount", "order_payment" -> "orderId"
                "supply_sale_item" -> "saleId"
                else -> "id"
            }
            val rows = sql.query("SELECT id, `$root` FROM `$table` WHERE version > 0").use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0) to c.getString(1)) }
            }
            leftovers(rows, seen[table].orEmpty(), busy).forEach { sql.execSQL("DELETE FROM `$table` WHERE id = ?", arrayOf<Any?>(it)) }
        }
    }

    fun upsert(sql: SupportSQLiteDatabase, table: String, row: Map<String, Any?>) {
        val names = row.keys.joinToString(", ") { "`$it`" }
        val marks = row.keys.joinToString(", ") { "?" }
        val updates = row.keys.filter { it != "id" }.joinToString(", ") { "`$it` = excluded.`$it`" }
        sql.execSQL(
            "INSERT INTO `$table` ($names) VALUES ($marks) ON CONFLICT(id) DO UPDATE SET $updates",
            row.values.toTypedArray(),
        )
    }

    fun row(sql: SupportSQLiteDatabase, table: String, id: String): Map<String, Any?>? =
        sql.query("SELECT * FROM `$table` WHERE id = ?", arrayOf<Any?>(id)).use { c ->
            if (!c.moveToFirst()) null else (0 until c.columnCount).associate { i -> c.getColumnName(i) to c.value(i) }
        }

    private fun currentVersion(sql: SupportSQLiteDatabase, table: String, id: String): Int? =
        sql.query("SELECT version FROM `$table` WHERE id = ?", arrayOf<Any?>(id)).use { if (it.moveToFirst()) it.getInt(0) else null }

    private fun Cursor.value(index: Int): Any? = when (getType(index)) {
        Cursor.FIELD_TYPE_NULL -> null
        Cursor.FIELD_TYPE_INTEGER -> getLong(index)
        else -> getString(index)
    }

    companion object {
        private val LOCAL_ONLY = setOf("outbox", "deferred_change", "kv")

        /** De las filas (id, a qué pertenece), las que el servidor no mandó y nadie está usando. */
        fun leftovers(rows: List<Pair<String, String>>, seen: Set<String>, busy: Set<String>): List<String> =
            rows.filter { (id, root) -> id !in seen && root !in busy }.map { it.first }

        fun searchKey(name: String, phone: String?): String = normalized(name) + " " + digits(phone)
    }
}
