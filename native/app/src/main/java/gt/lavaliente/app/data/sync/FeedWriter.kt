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

    fun apply(sql: SupportSQLiteDatabase, entity: String, id: String, version: Int, deleted: Boolean, data: JsonObject) {
        val table = tableOf(entity)
        val columns = columns(sql, table)
        if (columns.isEmpty()) return // una entidad que esta versión no conoce
        if (deleted) {
            sql.execSQL("DELETE FROM `$table` WHERE id = ?", arrayOf<Any?>(id))
            return
        }
        if (version < (currentVersion(sql, table, id) ?: 0)) return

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
        fun searchKey(name: String, phone: String?): String = normalized(name) + " " + digits(phone)
    }
}
