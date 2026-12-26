package gt.lavaliente.app.domain

import gt.lavaliente.app.core.Cents
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.Fixed2
import gt.lavaliente.app.core.ONE
import gt.lavaliente.app.core.said
import gt.lavaliente.app.core.quantity
import gt.lavaliente.app.data.db.Promotion
import gt.lavaliente.app.data.db.ServiceOption
import gt.lavaliente.app.data.db.ServicePrice
import gt.lavaliente.app.data.db.ServiceType
import gt.lavaliente.app.data.net.JSON
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

/*
 * Cuánto cuesta una boleta, calculado en el teléfono.
 *
 * Es el gemelo de `BACKEND/src/modules/orders/pricing.py` y tiene que dar el
 * mismo número: el mostrador ve el total mientras captura, con señal o sin ella.
 * La cifra oficial sigue siendo la del servidor, que la recalcula al subir.
 */

const val WASH_BY_WEIGHT = "wash_by_weight"
const val WASH_TUB = "wash_tub"
const val DRY = "dry"
const val HAND_WASH = "hand_wash"
const val URGENT = "urgent_service"
const val PICKUP = "pickup"
const val DELIVERY = "delivery"

private const val PER_UNIT = "per_unit"
private const val TIERED = "tiered"
private const val VARIABLE = "variable"
private const val MAX_DESCRIPTION = 160

val ServiceType.isTiered: Boolean get() = pricingMode == TIERED
val ServiceType.isVariable: Boolean get() = pricingMode == VARIABLE

/** Un servicio elegido: qué, cuál opción, cuántos. `amount` solo si es variable. */
data class ChargeDraft(val service: String, val option: String? = null, val quantity: Long = ONE, val amount: Cents? = null)

sealed interface DiscountDraft {
    data class Manual(val reason: String, val amount: Cents) : DiscountDraft
    data class Promo(val code: String) : DiscountDraft
}

data class PricedCharge(
    val service: ServiceType,
    val option: ServiceOption?,
    val description: String,
    val quantity: Long,
    val unitPrice: Cents,
    val amount: Cents,
)

data class PricedDiscount(val description: String, val amount: Cents, val promotion: Promotion?)

data class PricedTicket(
    val charges: List<PricedCharge>,
    val discounts: List<PricedDiscount>,
    val subtotal: Cents,
    val discountTotal: Cents,
    /** Vale la pena decirlo, pero no detiene a nadie. */
    val warnings: List<String>,
    /** Sin resolver esto el total estaría mal. */
    val blockers: List<String>,
) {
    val total: Cents get() = subtotal - discountTotal
    /** Sin servicios también se guarda: se recibe la ropa y después se dice qué se le hace. */
    val canSave: Boolean get() = blockers.isEmpty()
    val hasServices: Boolean get() = charges.isNotEmpty()

    companion object {
        val EMPTY = PricedTicket(emptyList(), emptyList(), 0, 0, emptyList(), emptyList())
    }
}

fun Promotion.serviceCodes(): List<String>? = appliesToServiceCodes?.let { raw ->
    runCatching { (JSON.parseToJsonElement(raw) as JsonArray).map { (it as JsonPrimitive).content } }.getOrDefault(emptyList())
}

fun Promotion.covers(day: String): Boolean = isActive && validFrom <= day && (validTo == null || day <= validTo)

fun Promotion.discountOn(base: Cents): Cents = when (discountType) {
    // `value` son centésimas de punto porcentual: dos escalas de cien.
    "percentage" -> Fixed2.divideHalfUp(base * value, 10_000)
    "fixed_amount" -> value
    "special_price" -> base - value
    else -> 0
}.coerceAtLeast(0)

/** El catálogo como estaba un día: la boleta del lunes se cobra a precio de lunes. */
class PriceBook(
    services: List<ServiceType>,
    options: List<ServiceOption>,
    prices: List<ServicePrice>,
    promotions: List<Promotion>,
    val day: String,
) {
    private val byCode = services.associateBy { it.code }
    private val byId = services.associateBy { it.id }
    private val optionsOf = options.groupBy { it.serviceTypeId }
    private val inForce = prices.filter { it.validFrom <= day && (it.validTo == null || day <= it.validTo) }
        .associateBy { it.serviceTypeId to it.serviceOptionId }
    private val promos = promotions.associateBy { it.code }

    val services: List<ServiceType> = services.filter { it.isActive }
    val promotions: List<Promotion> = promotions.filter { it.covers(day) }

    fun service(code: String): ServiceType? = byCode[code]
    fun serviceById(id: String): ServiceType? = byId[id]
    fun options(service: ServiceType): List<ServiceOption> = optionsOf[service.id].orEmpty().filter { it.isActive }
    fun option(service: ServiceType, code: String?): ServiceOption? = optionsOf[service.id]?.firstOrNull { it.code == code }
    fun optionById(service: ServiceType, id: String?): ServiceOption? = optionsOf[service.id]?.firstOrNull { it.id == id }
    fun promotion(code: String): Promotion? = promos[code]

    /** `null` si no hay precio vigente. Nunca cero: gratis por error es peor. */
    fun price(service: ServiceType, option: ServiceOption?): Cents? = inForce[service.id to option?.id]?.price

    companion object {
        fun empty(day: String) = PriceBook(emptyList(), emptyList(), emptyList(), emptyList(), day)
    }
}

fun priceTicket(
    charges: List<ChargeDraft>,
    discounts: List<DiscountDraft>,
    book: PriceBook,
    weight: Long? = null,
    pieces: Int = 0,
): PricedTicket {
    val blockers = ArrayList<String>()
    val priced = charges.mapNotNull { priceCharge(it, book, blockers) }

    val byWeight = charges.filter { it.service == WASH_BY_WEIGHT }
    if (byWeight.isNotEmpty()) {
        val billed = byWeight.sumOf { it.quantity }
        if (weight == null || weight <= 0) {
            blockers += "Falta el peso de la ropa."
        } else if (billed != weight) {
            blockers += "El peso anotado (${weight.quantity()} lb) no es el que se está cobrando (${billed.quantity()} lb)."
        }
    }

    val subtotal = priced.sumOf { it.amount }
    val rebates = priceDiscounts(discounts, priced, book, blockers)
    var discountTotal = rebates.sumOf { it.amount }
    if (discountTotal > subtotal) {
        blockers += "El descuento es mayor que el total."
        discountTotal = subtotal
    }
    return PricedTicket(priced, rebates, subtotal, discountTotal, handWashWarnings(charges, book, pieces), blockers)
}

private fun priceCharge(draft: ChargeDraft, book: PriceBook, blockers: MutableList<String>): PricedCharge? {
    val service = book.service(draft.service)
    if (service == null) {
        blockers += "Un servicio de esta boleta ya no está en la lista de precios."
        return null
    }
    if (service.pricingMode == VARIABLE) {
        val amount = draft.amount
        if (amount == null || amount <= 0) {
            blockers += "Falta cuánto se cobra por ${service.name.lowercase()}."
            return null
        }
        return PricedCharge(service, null, service.name, ONE, amount, amount)
    }
    if (service.pricingMode != PER_UNIT && service.pricingMode != TIERED) {
        blockers += "Hay que actualizar la app para cobrar ${service.name.lowercase()}."
        return null
    }
    if (draft.quantity <= 0) return null

    val option = if (service.isTiered) {
        book.option(service, draft.option) ?: run {
            blockers += "Falta elegir cuál ${service.name.lowercase()}."
            return null
        }
    } else {
        null
    }
    val description = (if (option == null) service.name else "${service.name} — ${option.name}").take(MAX_DESCRIPTION)
    val price = book.price(service, option)
    if (price == null) {
        blockers += "«$description» no tiene precio para ese día."
        return null
    }
    return PricedCharge(service, option, description, draft.quantity, price, Fixed2.multiply(price, draft.quantity))
}

private fun priceDiscounts(
    discounts: List<DiscountDraft>,
    priced: List<PricedCharge>,
    book: PriceBook,
    blockers: MutableList<String>,
): List<PricedDiscount> {
    val used = HashSet<String>()
    return discounts.mapNotNull { draft ->
        when (draft) {
            is DiscountDraft.Manual ->
                if (draft.amount <= 0) null else PricedDiscount(draft.reason, draft.amount, null)

            is DiscountDraft.Promo -> {
                val promotion = book.promotion(draft.code)
                val amount = promotion?.discountOn(baseFor(promotion, priced)) ?: 0
                when {
                    !used.add(draft.code) -> null
                    promotion == null -> null.also { blockers += "Esa promoción ya no existe. Quitala para seguir." }
                    !promotion.covers(book.day) -> null.also {
                        blockers += "«${promotion.name}» no está vigente ${Days.parse(book.day).said()}. Quitala para seguir."
                    }
                    amount <= 0 -> null.also { blockers += "«${promotion.name}» no rebaja nada en esta boleta. Quitala para seguir." }
                    else -> PricedDiscount(promotion.name.take(MAX_DESCRIPTION), amount, promotion)
                }
            }
        }
    }
}

private fun baseFor(promotion: Promotion, priced: List<PricedCharge>): Cents {
    val codes = promotion.serviceCodes()
    return priced.filter { codes == null || it.service.code in codes }.sumOf { it.amount }
}

/** Lo que rebajaría si se eligiera; cero si aquí no sirve de nada. */
fun estimate(promotion: Promotion, priced: PricedTicket): Cents = promotion.discountOn(baseFor(promotion, priced.charges))

/** El nivel de lavado a mano que corresponde a tantas piezas. */
fun handWashLevel(options: List<ServiceOption>, pieces: Int): ServiceOption? =
    options.firstOrNull { (it.minQuantity ?: 0) <= pieces && pieces <= (it.maxQuantity ?: Int.MAX_VALUE) }

/** Si además va ropa a la lavadora, lo que se lava a mano es solo una parte de
 *  las prendas y no hay con qué comparar. */
fun allByHand(charges: List<ChargeDraft>): Boolean = charges.none { it.service == WASH_BY_WEIGHT || it.service == WASH_TUB }

private fun handWashWarnings(charges: List<ChargeDraft>, book: PriceBook, pieces: Int): List<String> =
    if (!allByHand(charges)) emptyList() else charges.filter { it.service == HAND_WASH && it.quantity > 0 }.mapNotNull { line ->
        val option = book.service(HAND_WASH)?.let { book.option(it, line.option) } ?: return@mapNotNull null
        val low = option.minQuantity
        val high = option.maxQuantity
        if (pieces == 0 || (low == null && high == null)) return@mapNotNull null
        if (pieces >= (low ?: 0) && pieces <= (high ?: Int.MAX_VALUE)) return@mapNotNull null
        "Elegiste ${if (high != null) "${low ?: 0} a $high" else "${low ?: 0} o más"} piezas y anotaste $pieces."
    }
