package gt.lavaliente.app.data.db

import androidx.room.Embedded
import androidx.room.Relation
import gt.lavaliente.app.core.Cents
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.quantity
import gt.lavaliente.app.core.short
import java.time.LocalDate

/** Los cinco momentos de una boleta, con las palabras del mostrador. */
enum class Stage(val wire: String, val label: String, val plural: String) {
    RECEIVED("received", "Sin lavar", "Sin lavar"),
    WASHING("in_progress", "Lavando", "Lavando"),
    READY("ready", "Lista", "Listas"),
    DELIVERED("delivered", "Entregada", "Entregadas"),
    CANCELLED("cancelled", "Anulada", "Anuladas");

    val isOpen: Boolean get() = this == RECEIVED || this == WASHING || this == READY

    companion object {
        fun of(wire: String): Stage = entries.firstOrNull { it.wire == wire } ?: RECEIVED
    }
}

enum class Method(val wire: String, val label: String) {
    CASH("cash", "Efectivo"),
    TRANSFER("transfer", "Transferencia");

    companion object {
        fun of(wire: String): Method = if (wire == TRANSFER.wire) TRANSFER else CASH
    }
}

/** El número con el que se pide una boleta en voz alta. */
fun folio(bookletSerial: String?, dailyNumber: Int): String = when {
    !bookletSerial.isNullOrBlank() -> bookletSerial
    dailyNumber > 0 -> "$dailyNumber"
    else -> "P${-dailyNumber}"
}

/** Una boleta entera: es como se lee siempre, nunca un encabezado suelto. */
data class Ticket(
    @Embedded val order: Order,
    @Relation(parentColumn = "customerId", entityColumn = "id") val customer: Customer?,
    @Relation(parentColumn = "id", entityColumn = "orderId") val garments: List<OrderGarment>,
    @Relation(parentColumn = "id", entityColumn = "orderId") val charges: List<OrderCharge>,
    @Relation(parentColumn = "id", entityColumn = "orderId") val discounts: List<OrderDiscount>,
    @Relation(parentColumn = "id", entityColumn = "orderId") val payments: List<OrderPayment>,
) {
    val id: String get() = order.id
    val stage: Stage get() = Stage.of(order.status)
    val name: String get() = customer?.fullName ?: "Cliente"
    val phone: String? get() = customer?.phone
    val paid: Cents get() = payments.sumOf { it.amount }
    val balance: Cents get() = order.total - paid
    val pieces: Int get() = order.totalPieces
    val folio: String get() = folio(order.bookletSerial, order.dailyNumber)

    /** Sin talonario, el número se repite cada día y hay que decir de cuál es. */
    val folioHint: String? get() = when {
        !order.bookletSerial.isNullOrBlank() -> null
        order.dailyNumber > 0 -> day.short()
        else -> "sin subir"
    }
    val day: LocalDate get() = Days.parse(order.orderDate)
    fun age(today: LocalDate): Int = Days.between(day, today)

    /** Se recibió la ropa y todavía nadie ha dicho qué se le hace: no tiene total,
     *  y un cero no quiere decir que ya esté pagada. */
    val needsServices: Boolean get() = charges.isEmpty() && stage.isOpen
}

/** Un pago con lo necesario para nombrarlo en la lista de la caja. */
data class PaymentLine(
    @Embedded val payment: OrderPayment,
    val bookletSerial: String?,
    val dailyNumber: Int,
    val customerName: String?,
    val orderStatus: String,
) {
    val folio: String get() = folio(bookletSerial, dailyNumber)
}

data class Sale(
    @Embedded val sale: SupplySale,
    @Relation(parentColumn = "id", entityColumn = "saleId") val items: List<SupplySaleItem>,
    @Relation(parentColumn = "customerId", entityColumn = "id") val customer: Customer?,
)

private val LOT = Regex(" \\(lote \\d+\\)$", RegexOption.IGNORE_CASE)

/** `Detergente bolsa (lote 1)` → `Detergente bolsa`: el lote es asunto del estante. */
val SupplySaleItem.name: String get() = description.replace(LOT, "")

/**
 * El cobro como se diría en voz alta. El sistema guarda `Lavado por tina — Tina
 * grande` y `Secado — Secado 40 min`; aquí se lee `Lavado por tina grande` y
 * `Secado 40 min`.
 */
fun chargeLabel(description: String): String {
    val service = description.substringBefore(" — ").trim()
    val option = description.substringAfter(" — ", "").trim()
    if (option.isEmpty()) return service
    val inside = option.substringAfter('(', "").substringBefore(')').trim()
    val last = service.substringAfterLast(' ')
    return when {
        inside.isNotEmpty() -> "$service, $inside"
        option.startsWith(service, ignoreCase = true) -> option
        option.startsWith("$last ", ignoreCase = true) -> service + option.drop(last.length)
        else -> "$service, ${option.replaceFirstChar { it.lowercase() }}"
    }
}

/** Con su cantidad: `2 × Secado 40 min`, `Lavado por peso, 8.5 libras`. */
fun chargeLabel(description: String, quantity: Long): String {
    val label = chargeLabel(description)
    return when {
        quantity % 100 != 0L || label.contains("peso", ignoreCase = true) -> "$label, ${quantity.quantity()} ${if (quantity == 100L) "libra" else "libras"}"
        quantity == 100L -> label
        else -> "${quantity.quantity()} × $label"
    }
}

data class PaidRow(val amount: Long, val method: String, val paidAt: Long)
data class UseCount(val id: String, val uses: Int)
data class ServiceIncome(val description: String, val amount: Long, val quantity: Long)
data class TopCustomer(val id: String, val fullName: String, val tickets: Int, val amount: Long)
data class CustomerStats(val tickets: Int, val amount: Long, val firstDay: String?, val lastDay: String?)
