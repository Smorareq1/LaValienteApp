package gt.lavaliente.app.data.net

import gt.lavaliente.app.core.Fixed2
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

val JSON = Json { ignoreUnknownKeys = true }

/** Un objeto JSON escrito como se lee: `jsonOf("amount" to "75.00", "method" to "cash")`. */
fun jsonOf(vararg pairs: Pair<String, Any?>): JsonObject = JsonObject(pairs.associate { (k, v) -> k to jsonValue(v) })

private fun jsonValue(value: Any?): JsonElement = when (value) {
    null -> JsonNull
    is JsonElement -> value
    is String -> JsonPrimitive(value)
    is Number -> JsonPrimitive(value)
    is Boolean -> JsonPrimitive(value)
    is Iterable<*> -> JsonArray(value.map(::jsonValue))
    else -> JsonPrimitive(value.toString())
}

fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
fun JsonObject.int(key: String): Int? = str(key)?.toDoubleOrNull()?.toInt()
fun JsonObject.long(key: String): Long? = str(key)?.toLongOrNull()
fun JsonObject.bool(key: String): Boolean = str(key) == "true"
fun JsonObject.cents(key: String): Long = Fixed2.parse(str(key)) ?: 0
fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
fun JsonObject.list(key: String): List<JsonObject> = (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
fun JsonObject.strings(key: String): List<String> =
    (this[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }

fun parseObject(text: String): JsonObject = JSON.parseToJsonElement(text) as JsonObject
