package gt.lavaliente.app.domain

import gt.lavaliente.app.core.Cents
import gt.lavaliente.app.core.capitalized
import gt.lavaliente.app.core.plural
import gt.lavaliente.app.data.db.ServiceOption
import gt.lavaliente.app.data.db.ServiceType

/*
 * Las opciones de un servicio —el tamaño de la tina, cuántas piezas a mano— como
 * se leen al recibir ropa y como las cambia el administrador.
 */

/** `1 a 4 piezas`, `10 piezas o más`. `null` si la opción no depende de cuántas son. */
fun rangeLabel(min: Int?, max: Int?): String? = when {
    min == null && max == null -> null
    max == null -> "${plural(min ?: 1, "pieza")} o más"
    (min ?: 1) == max -> plural(max, "pieza")
    else -> "${min ?: 1} a $max piezas"
}

private const val RANGE = "(?:\\d+ a \\d+ piezas|\\d+ piezas?(?: o más)?)"
private val WITH_RANGE = Regex("\\s*\\($RANGE\\)$|^$RANGE$", RegexOption.IGNORE_CASE)

/** `Tina grande`, `40 min`, `5 a 9 piezas`: solo lo que distingue a una opción de otra. */
fun optionLabel(service: ServiceType, option: ServiceOption): String {
    rangeLabel(option.minQuantity, option.maxQuantity)?.let { return it }
    val inside = option.name.substringAfter('(', "").substringBefore(')')
    if (inside.isNotEmpty()) return inside
    return option.name.removePrefix(service.name).trim().ifEmpty { option.name }
}

/** ¿Sus opciones van según cuántas piezas son? */
fun byPieces(service: ServiceType, options: List<ServiceOption>): Boolean =
    service.code == HAND_WASH || options.any { it.minQuantity != null || it.maxQuantity != null }

/** Una opción mientras se cambia. Sin [id] todavía no existe. */
data class OptionDraft(val id: String?, val name: String, val price: Cents?, val min: Int? = null, val max: Int? = null) {
    val range: String? get() = rangeLabel(min, max)

    /**
     * Como queda guardada. El rango va escrito en el nombre porque eso es lo que se
     * copia en la boleta y lo que lee el cliente: cambiarlo en un lado y no en el
     * otro dejaría «1 a 4 piezas» en una que ya llega a seis.
     */
    val fullName: String get() {
        val pieces = range ?: return name.trim()
        return if (name.isBlank()) pieces.capitalized() else "${name.trim()} ($pieces)"
    }
}

/** Las que se ofrecen hoy, listas para cambiarse y en el orden en que salen. */
fun optionDrafts(service: ServiceType, book: PriceBook): List<OptionDraft> {
    val options = book.options(service)
    val pieces = byPieces(service, options)
    return options.sortedBy { if (pieces) it.minQuantity ?: 0 else it.sortOrder }.map {
        if (pieces) {
            OptionDraft(it.id, it.name.replace(WITH_RANGE, "").trim(), book.price(service, it), it.minQuantity, it.maxQuantity)
        } else {
            OptionDraft(it.id, it.name, book.price(service, it))
        }
    }
}

/**
 * Cada una empieza donde termina la de antes.
 *
 * Quien cambia los rangos solo dice hasta dónde llega cada uno; el principio de la
 * que sigue se corre solo. Así no puede quedar un número de piezas sin precio, ni
 * uno con dos.
 */
fun List<OptionDraft>.chained(from: Int = firstOrNull()?.min ?: 1): List<OptionDraft> {
    var next = from
    return map { option -> option.copy(min = next).also { next = (option.max ?: next) + 1 } }
}

/** Hasta cuántas piezas puede llegar la opción [index] sin comerse a la que sigue. */
fun List<OptionDraft>.reach(index: Int): Int? = getOrNull(index + 1)?.max?.minus(1)

/** Sin la opción [index]: lo que cubría pasa a la que sigue. */
fun List<OptionDraft>.withoutRange(index: Int): List<OptionDraft> =
    filterIndexed { at, _ -> at != index }.chained(firstOrNull()?.min ?: 1)

/** Una más al final. Si la última no tenía tope, ahora termina donde empieza esta. */
fun List<OptionDraft>.plusRange(start: Int, option: OptionDraft): List<OptionDraft> {
    val last = lastOrNull() ?: return listOf(option.copy(min = start))
    return dropLast(1) + last.copy(max = last.max ?: (start - 1)) + option.copy(min = start)
}
