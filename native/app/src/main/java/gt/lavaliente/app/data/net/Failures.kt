package gt.lavaliente.app.data.net

import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.since
import java.io.IOException

/** No se llegó al servidor. No es culpa de nadie: se reintenta solo. */
class Offline(cause: Throwable? = null) : IOException("offline", cause)

/** El servidor contestó que no. */
class Refused(val status: Int, val detail: String) : Exception(detail)

/** La sesión terminó y hay que volver a escribir la contraseña. */
class SessionOver : Exception("session over")

/** Un problema dicho de una vez en español, para mostrarlo tal cual. */
open class Problem(message: String) : Exception(message)

class WrongPassword : Problem("El usuario o la contraseña no coinciden.")

fun Throwable.friendly(): String = when (this) {
    is Problem -> message.orEmpty()
    is Offline -> "Sin internet. Revisá la señal e intentá otra vez."
    is SessionOver -> "Tu sesión terminó. Entrá de nuevo con tu contraseña."
    is Refused -> when {
        status == 403 -> "Tu usuario no tiene permiso para hacer esto. Pedíselo al administrador."
        status >= 500 -> "El sistema tuvo un problema. Intentá otra vez en un momento."
        else -> spanishReason(detail)
    }
    is IOException -> "Sin internet. Revisá la señal e intentá otra vez."
    else -> "Algo no salió bien. Intentá otra vez."
}

private fun reason(pattern: String, say: (MatchResult) -> String) = Regex(pattern) to say

private val REASONS: List<Pair<Regex, (MatchResult) -> String>> = listOf(
    reason("Day (\\S+?)\\.? is already closed") { m -> "La caja ${dayLabel(m)} ya está cerrada. Un administrador puede volver a abrirla en Caja." },
    reason("Booklet (\\S+) has already") { m -> "La boleta ${m.groupValues[1]} ya está anotada en otro pedido. Cambiale el número." },
    reason("not enough (.+): (\\S+) asked for, (\\S+) available") { m ->
        "No alcanza ${m.groupValues[1]}: quedan ${m.groupValues[3].removeSuffix(".00")}."
    },
    reason("nothing left to collect") { _ -> "Esta boleta ya estaba pagada: el cobro se registró desde otro teléfono." },
    reason("larger than the balance of (\\S+?)\\.?$") { m -> "El pago es mayor que lo que debe (Q${m.groupValues[1]})." },
    reason("'delivered' can no longer be delivered") { _ -> "Esta boleta ya se entregó desde otro teléfono." },
    reason("'cancelled' can no longer|voided order") { _ -> "Esta boleta está anulada." },
    reason("can no longer be edited") { _ -> "Esta boleta ya se entregó o se anuló, así que no se puede corregir." },
    reason("can no longer be voided") { _ -> "Esta boleta ya no se puede anular porque la ropa ya salió o ya está lista." },
    reason("cannot become") { _ -> "Otro teléfono ya cambió esta boleta de lugar." },
    reason("changed since you last saw it") { _ -> "Alguien cambió esto desde otro teléfono." },
    reason("lacks the required permission") { _ -> "Tu usuario no tiene permiso para hacer esto." },
    reason("device was revoked") { _ -> "Este teléfono fue dado de baja. Hablá con el administrador." },
    reason("Invalid username or password") { _ -> "El usuario o la contraseña no coinciden." },
    reason("customer is archived") { _ -> "Ese cliente está archivado." },
    reason("Customer not found") { _ -> "El cliente de esta boleta no está en el sistema." },
    reason("Order not found") { _ -> "Esa boleta no está en el sistema." },
    reason("promotion '(.+)' is not in force") { m -> "La promoción «${m.groupValues[1]}» no estaba vigente ese día." },
    reason("takes nothing off") { _ -> "Esa promoción no rebaja nada en este pedido." },
    reason("discount cannot exceed") { _ -> "El descuento es mayor que el total." },
    reason("no longer on sale|takes no new lots") { _ -> "Ese producto ya no está a la venta." },
    reason("no services yet") { _ -> "A esta boleta todavía no le han puesto qué se le hace." },
    reason("no (active )?(service|option)\\b|has no price|no price in force") { _ -> "Ese servicio ya no está en la lista de precios." },
    reason("working day is already registered") { _ -> "La entrada de esa persona ya está anotada." },
    reason("end of a working day has to come after") { _ -> "La salida tiene que ser después de la entrada." },
    reason("category '(.+)' is no longer") { m -> "La categoría «${m.groupValues[1]}» ya no se usa." },
    reason("username already exists") { _ -> "Ya hay alguien con ese usuario. Probá con otro." },
    reason("same name") { _ -> "Hay dos opciones con el mismo nombre." },
    reason("already covers|starts after it ends") { _ -> "Dos opciones tienen las mismas piezas. Revisá hasta dónde llega cada una." },
    reason("already exists") { _ -> "Ya existe uno igual. Probá con otro nombre." },
    reason("cannot deactivate itself") { _ -> "No podés desactivar tu propio usuario." },
    reason("has not happened yet") { _ -> "Ese día todavía no llega." },
    reason("not a JPEG") { _ -> "Ese archivo no es una foto." },
    reason("shift has to end after") { _ -> "El turno tiene que terminar después de empezar." },
)

private fun dayLabel(match: MatchResult): String =
    runCatching { Days.parse(match.groupValues[1]).since() }.getOrDefault("de ese día")

/**
 * El servidor explica sus negativas en inglés y para programadores. Aquí se dicen
 * como las diría alguien en el mostrador; lo que no se reconoce no se muestra
 * crudo, porque un texto técnico no le sirve a quien está atendiendo.
 */
fun spanishReason(detail: String): String {
    for ((pattern, say) in REASONS) pattern.find(detail)?.let { return say(it) }
    return "El sistema no aceptó este cambio. Revisá los datos e intentá otra vez."
}
