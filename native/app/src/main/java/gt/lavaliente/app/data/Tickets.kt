package gt.lavaliente.app.data

import gt.lavaliente.app.core.Cents
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.Fixed2
import gt.lavaliente.app.core.properName
import gt.lavaliente.app.core.quetzales
import gt.lavaliente.app.data.db.AppDb
import gt.lavaliente.app.data.db.Method
import gt.lavaliente.app.data.db.OrderPayment
import gt.lavaliente.app.data.db.Stage
import gt.lavaliente.app.data.db.Ticket
import gt.lavaliente.app.data.net.Problem
import gt.lavaliente.app.data.net.jsonOf
import gt.lavaliente.app.data.net.obj
import gt.lavaliente.app.data.net.parseObject
import gt.lavaliente.app.data.sync.FeedWriter
import gt.lavaliente.app.data.sync.Store
import gt.lavaliente.app.data.sync.Written
import gt.lavaliente.app.data.sync.newId
import gt.lavaliente.app.domain.ChargeDraft
import gt.lavaliente.app.domain.DiscountDraft
import gt.lavaliente.app.domain.PricedTicket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.json.JsonObject

/** El dinero que cambia de manos en una boleta. */
data class Money(val amount: Cents, val method: Method, val reference: String? = null)

/** Una boleta lista para guardarse: lo elegido y lo que resultó costar. */
data class TicketContent(
    val customerId: String,
    /** Nombre y teléfono, si el cliente se está registrando aquí mismo. */
    val newCustomer: Pair<String, String?>?,
    val day: String,
    val serial: String?,
    val nit: String?,
    val weight: Long?,
    val notes: String?,
    val garments: List<Triple<String, Int, String?>>,
    val charges: List<ChargeDraft>,
    val discounts: List<DiscountDraft>,
    val priced: PricedTicket,
)

class Tickets(
    private val db: AppDb,
    private val store: Store,
    private val sessions: Sessions,
    private val till: Till,
    scope: CoroutineScope,
) {
    /** Todo lo que está en la tienda. `null` mientras se lee por primera vez. */
    val open: StateFlow<List<Ticket>?> = db.tickets().open().stateIn(scope, SharingStarted.Eagerly, null)

    /** La boleta, si es de las que siguen aquí: está en memoria y se puede pintar sin esperar. */
    fun known(id: String): Ticket? = open.value?.firstOrNull { it.id == id }

    fun one(id: String): Flow<Ticket?> = db.tickets().one(id)
    suspend fun get(id: String): Ticket? = db.tickets().get(id)
    fun delivered(limit: Int = 60): Flow<List<Ticket>> = db.tickets().delivered(limit)
    fun ofCustomer(id: String): Flow<List<Ticket>> = db.tickets().ofCustomer(id)
    fun owing(): Flow<List<Ticket>> = db.tickets().owing()

    /** La última de esta persona que sí dice qué se le hizo, para repetirlo. */
    suspend fun lastOf(customerId: String, except: String): Ticket? = db.tickets().lastOf(customerId, except)
    suspend fun search(normalizedText: String): List<Ticket> =
        db.tickets().search(normalizedText, normalizedText.toIntOrNull() ?: 0)

    /** El número que sigue en el talonario, según los últimos que se anotaron. */
    suspend fun suggestedSerial(): String? {
        var next = nextSerial(db.tickets().recentSerials()) ?: return null
        while (db.tickets().withSerial(next, "") != null) next = nextSerial(listOf(next)) ?: return null
        return next
    }

    /** Por qué no se puede usar ese número, o `null` si está libre. */
    suspend fun serialProblem(serial: String, except: String): String? = when (db.tickets().withSerial(serial, except)) {
        null -> null
        Stage.CANCELLED.wire -> "El $serial es de una boleta anulada. Usá otro número."
        else -> "La boleta $serial ya está anotada. Revisá el número."
    }

    private val me: String? get() = sessions.profile?.id

    // -- recibir y corregir --------------------------------------------------

    suspend fun create(id: String, content: TicketContent, advance: Money?): Written<String> {
        val number = (db.tickets().lowestProvisional() ?: 0) - 1
        return store.write {
            val dependsOn = addCustomer(content) ?: content.customerId.takeIf { row("customer", it)?.get("version") == 0L }
            put(
                "orders", id,
                "orderDate" to content.day, "dailyNumber" to number, "status" to Stage.RECEIVED.wire,
                "receivedById" to me, "createdAt" to now, *header(content),
            )
            writeLines(id, content)
            val paymentId = newId()
            if (advance != null) putPayment(paymentId, id, advance, isAdvance = true)
            op(
                "order", "create", id,
                body(content, "order_date" to content.day, "advance_payment" to advance?.let { payment(paymentId, it, true) }),
                title = "Recibir ropa de ${customerName(content.customerId)}",
                dependsOn = dependsOn,
            )
            id
        }
    }

    suspend fun update(ticket: Ticket, content: TicketContent): Written<String> = store.write {
        val id = ticket.id
        val dependsOn = addCustomer(content) ?: content.customerId.takeIf { row("customer", it)?.get("version") == 0L }
        put("orders", id, *header(content))
        listOf("order_garment", "order_charge", "order_discount").forEach { deleteWhere(it, "orderId", id) }
        writeLines(id, content)
        val rejected = stuckOp("order", id, "create", "update")
        if (rejected?.opType == "create") {
            // El servidor nunca la aceptó: se arregla la original en vez de mandar
            // una corrección de algo que no existe.
            val before = parseObject(rejected.payload)
            rewriteOp(
                rejected,
                body(content, "order_date" to ticket.order.orderDate, "advance_payment" to before.obj("advance_payment")),
            )
        } else if (rejected != null) {
            rewriteOp(rejected, body(content))
        } else {
            op("order", "update", id, body(content), "Corregir la boleta ${ticket.folio}", dependsOn = dependsOn, versioned = true)
        }
        id
    }

    private fun Store.Tx.addCustomer(content: TicketContent): String? {
        val (name, phone) = content.newCustomer ?: return null
        createCustomer(content.customerId, name, phone)
        return content.customerId
    }

    private fun Store.Tx.customerName(id: String): String = row("customer", id)?.get("fullName") as String? ?: "un cliente"

    private fun header(content: TicketContent): Array<Pair<String, Any?>> = arrayOf(
        "bookletSerial" to content.serial,
        "customerId" to content.customerId,
        "nit" to content.nit,
        "weightLbs" to content.weight,
        "totalPieces" to content.garments.sumOf { it.second },
        "observations" to content.notes,
        "subtotal" to content.priced.subtotal,
        "discountTotal" to content.priced.discountTotal,
        "total" to content.priced.total,
    )

    private fun Store.Tx.writeLines(orderId: String, content: TicketContent) {
        content.garments.forEach { (type, count, notes) ->
            put("order_garment", newId(), "orderId" to orderId, "garmentTypeId" to type, "quantity" to count, "notes" to notes)
        }
        content.priced.charges.forEach { line ->
            put(
                "order_charge", newId(),
                "orderId" to orderId, "serviceTypeId" to line.service.id, "serviceOptionId" to line.option?.id,
                "description" to line.description, "quantity" to line.quantity, "unitPrice" to line.unitPrice, "amount" to line.amount,
            )
        }
        content.priced.discounts.forEach { line ->
            put(
                "order_discount", newId(),
                "orderId" to orderId, "promotionId" to line.promotion?.id, "description" to line.description, "amount" to line.amount,
            )
        }
    }

    private fun body(content: TicketContent, vararg extra: Pair<String, Any?>): JsonObject = jsonOf(
        *extra,
        "booklet_serial" to content.serial,
        "customer_id" to content.customerId,
        "nit" to content.nit,
        "weight_lbs" to content.weight?.let(Fixed2::wire),
        "observations" to content.notes,
        "garments" to content.garments.map { (type, count, notes) ->
            jsonOf("garment_type_id" to type, "quantity" to count, "notes" to notes)
        },
        "charges" to content.charges.map { line ->
            if (line.amount != null) {
                jsonOf("service_code" to line.service, "amount" to Fixed2.wire(line.amount))
            } else {
                jsonOf("service_code" to line.service, "option_code" to line.option, "quantity" to Fixed2.wire(line.quantity))
            }
        },
        "discounts" to content.discounts.map { item ->
            when (item) {
                is DiscountDraft.Promo -> jsonOf("promotion_code" to item.code)
                is DiscountDraft.Manual -> jsonOf("description" to item.reason, "amount" to Fixed2.wire(item.amount))
            }
        },
    )

    // -- dinero ---------------------------------------------------------------

    private fun payment(id: String, money: Money, isAdvance: Boolean): JsonObject = jsonOf(
        "id" to id,
        "amount" to Fixed2.wire(money.amount),
        "method" to money.method.wire,
        "is_advance" to isAdvance,
        "reference" to money.reference,
    )

    private fun Store.Tx.putPayment(id: String, orderId: String, money: Money, isAdvance: Boolean) = put(
        "order_payment", id,
        "orderId" to orderId, "amount" to money.amount, "method" to money.method.wire, "isAdvance" to isAdvance,
        "reference" to money.reference, "receivedById" to me, "paidAt" to now,
    )

    /** Un abono, o lo que quedó debiendo. */
    suspend fun pay(ticket: Ticket, money: Money): Written<Unit> = store.write(undoable = true) {
        val id = newId()
        putPayment(id, ticket.id, money, isAdvance = ticket.stage.isOpen)
        op(
            "order_payment", "create", id,
            jsonOf(
                "order_id" to ticket.id, "amount" to Fixed2.wire(money.amount), "method" to money.method.wire,
                "is_advance" to ticket.stage.isOpen, "reference" to money.reference,
            ),
            title = "Cobrar ${money.amount.quetzales()} de la boleta ${ticket.folio}",
            root = ticket.id,
        )
    }

    suspend fun voidPayment(ticket: Ticket, payment: OrderPayment): Written<Unit> = store.write(undoable = true) {
        eraseTicketPayment(ticket, payment)
    }

    private fun Store.Tx.eraseTicketPayment(ticket: Ticket, payment: OrderPayment) {
        delete("order_payment", payment.id)
        op(
            "order_payment", "void", payment.id, jsonOf("order_id" to ticket.id),
            title = "Quitar el cobro de ${payment.amount.quetzales()} de la boleta ${ticket.folio}",
            root = ticket.id,
        )
    }

    // -- lo que le pasa a la ropa ---------------------------------------------

    suspend fun move(ticket: Ticket, to: Stage): Written<Unit> = store.write(undoable = true) {
        walk(ticket, to)
    }

    /** De "sin lavar" a "lista" son dos pasos para el servidor y uno para quien
     *  tiene la ropa en la mano. */
    private fun Store.Tx.walk(ticket: Ticket, to: Stage) {
        val path = when {
            ticket.stage == to -> emptyList()
            to == Stage.WASHING || ticket.stage == Stage.WASHING -> listOf(to)
            else -> listOf(Stage.WASHING, to)
        }
        for (step in path) {
            put("orders", ticket.id, "status" to step.wire)
            op("order", "status", ticket.id, jsonOf("status" to step.wire), "Boleta ${ticket.folio}: ${step.label.lowercase()}")
        }
    }

    /**
     * Entregar, cobrando lo que falte.
     *
     * [returned] solo trae las prendas que no salieron completas. Si el cliente
     * había dejado de más, el vuelto ([change]) se anota como salida de la caja: el
     * dinero sale del cajón de hoy, y sin esa línea el cierre no cuadra.
     */
    suspend fun deliver(ticket: Ticket, money: Money?, returned: Map<String, Int> = emptyMap(), change: Cents = 0): Written<Unit> =
        store.write(undoable = true) {
            put("orders", ticket.id, "status" to Stage.DELIVERED.wire, "deliveredAt" to now, "deliveredById" to me)
            ticket.garments.forEach { line ->
                put("order_garment", line.id, "quantityDelivered" to (returned[line.garmentTypeId] ?: line.quantity))
            }
            val paymentId = newId()
            if (money != null) putPayment(paymentId, ticket.id, money, isAdvance = false)
            op(
                "order", "deliver", ticket.id,
                jsonOf(
                    "garments" to returned.map { (type, count) -> jsonOf("garment_type_id" to type, "quantity_delivered" to count) },
                    "payment" to money?.let { payment(paymentId, it, false) },
                ),
                title = "Entregar la boleta ${ticket.folio} de ${ticket.name}",
            )
            if (change > 0) giveBack(ticket, change, changeOf(ticket))
        }

    /** El vuelto que ya se dio por esta boleta. Si volvió al estante y se entrega
     *  otra vez, no se da dos veces. */
    fun changeGiven(ticket: Ticket): Flow<Cents> = db.cash().spentOn(changeOf(ticket))

    private fun changeOf(ticket: Ticket): String = "Vuelto de la boleta ${ticket.folio}"

    /** Se entregó la que no era. La ropa vuelve al estante. */
    suspend fun takeBack(ticket: Ticket, alsoPayments: List<OrderPayment>): Written<Unit> = store.write {
        put("orders", ticket.id, "status" to Stage.READY.wire, "deliveredAt" to null, "deliveredById" to null)
        ticket.garments.forEach { put("order_garment", it.id, "quantityDelivered" to null) }
        op("order", "reopen", ticket.id, jsonOf(), "Regresar la boleta ${ticket.folio} al estante")
        alsoPayments.forEach { eraseTicketPayment(ticket, it) }
    }

    /** Anular. [giveMoneyBack] devuelve lo que ya había pagado. */
    suspend fun cancel(ticket: Ticket, reason: String, giveMoneyBack: Boolean): Written<Unit> = store.write(undoable = true) {
        if (ticket.stage == Stage.READY) walk(ticket, Stage.WASHING)
        if (giveMoneyBack) {
            val today = Days.today(now)
            val (fromToday, older) = ticket.payments.partition { Days.of(it.paidAt) == today }
            // Lo de hoy se borra, como si no hubiera entrado. Lo de otro día ya
            // quedó en aquella caja: sale de la de hoy.
            fromToday.forEach { eraseTicketPayment(ticket, it) }
            val rest = older.sumOf { it.amount }
            if (rest > 0) giveBack(ticket, rest, "Devolución de la boleta ${ticket.folio}")
        }
        put("orders", ticket.id, "status" to Stage.CANCELLED.wire, "cancelledAt" to now, "cancelledById" to me, "cancelReason" to reason)
        op("order", "cancel", ticket.id, jsonOf("reason" to reason), "Anular la boleta ${ticket.folio}")
    }

    /** Va detrás de la boleta: si el sistema no acepta la entrega, el gasto tampoco sube. */
    private fun Store.Tx.giveBack(ticket: Ticket, amount: Cents, concept: String) {
        if (sessions.profile?.access?.can("expenses.create") == false) return
        with(till) { addExpense(newId(), ExpenseDraft(concept, amount, Days.today(now).toString()), defaultCategory(), dependsOn = ticket.id) }
    }

    companion object {
        /**
         * El siguiente de un talonario. Se toma el mayor de los últimos números del
         * mismo largo: alguien puede haber anotado una boleta atrasada, y un
         * `101` suelto no debe ganarle a una serie que va por `10433`.
         */
        fun nextSerial(recent: List<String>): String? {
            if (recent.firstOrNull().isNullOrBlank()) return null
            val numeric = recent.filter { s -> s.isNotEmpty() && s.length <= 9 && s.all(Char::isDigit) }
            val newest = numeric.firstOrNull() ?: return null
            val series = numeric.filter { it.length == newest.length && kotlin.math.abs(it.toLong() - newest.toLong()) < 60 }
            val next = series.maxOf { it.toLong() } + 1
            return next.toString().padStart(newest.length, '0')
        }
    }
}

/** Compartido por la boleta nueva y por la pantalla de clientes. */
internal fun Store.Tx.createCustomer(id: String, rawName: String, phone: String?, nit: String? = null, address: String? = null, notes: String? = null) {
    val name = properName(rawName)
    if (name.length < 2) throw Problem("Falta el nombre del cliente.")
    put(
        "customer", id,
        "fullName" to name, "phone" to phone, "nit" to nit, "email" to null, "address" to address, "notes" to notes,
        "isActive" to true, "searchKey" to FeedWriter.searchKey(name, phone),
    )
    op(
        "customer", "create", id,
        jsonOf("full_name" to name, "phone" to phone, "nit" to nit, "address" to address, "notes" to notes),
        title = "Registrar a $name",
    )
}
