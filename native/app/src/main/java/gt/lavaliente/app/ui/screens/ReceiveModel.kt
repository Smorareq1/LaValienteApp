package gt.lavaliente.app.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import gt.lavaliente.app.Core
import gt.lavaliente.app.core.Cents
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.ONE
import gt.lavaliente.app.data.CatalogData
import gt.lavaliente.app.data.Money
import gt.lavaliente.app.data.Prefs
import gt.lavaliente.app.data.TicketContent
import gt.lavaliente.app.data.db.Customer
import gt.lavaliente.app.data.db.Method
import gt.lavaliente.app.data.db.ServiceOption
import gt.lavaliente.app.data.db.ServiceType
import gt.lavaliente.app.data.db.Ticket
import gt.lavaliente.app.data.net.JSON
import gt.lavaliente.app.data.sync.newId
import gt.lavaliente.app.domain.ChargeDraft
import gt.lavaliente.app.domain.DiscountDraft
import gt.lavaliente.app.domain.HAND_WASH
import gt.lavaliente.app.domain.PriceBook
import gt.lavaliente.app.domain.PricedTicket
import gt.lavaliente.app.domain.WASH_BY_WEIGHT
import gt.lavaliente.app.domain.isTiered
import gt.lavaliente.app.domain.isVariable
import gt.lavaliente.app.domain.priceTicket
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** Cuándo paga. Lo normal es al recoger, y es lo que viene marcado. */
enum class Pays { LATER, ALL, PART }

@Serializable
data class DraftCharge(val service: String, val option: String? = null, val quantity: Long = ONE, val amount: Cents? = null)

/** Una boleta a medio hacer. Se guarda sola en cada toque: contestar el teléfono
 *  o quedarse sin batería no obliga a empezar otra vez. */
@Serializable
data class TicketDraft(
    val ticketId: String,
    val startedAt: Long,
    val step: Int = 0,
    val customerId: String? = null,
    val newName: String? = null,
    val newPhone: String? = null,
    val garments: Map<String, Int> = emptyMap(),
    val garmentNotes: Map<String, String> = emptyMap(),
    val charges: List<DraftCharge> = emptyList(),
    /** Un peso anotado sin cobrarse por peso, en boletas que ya lo traían. */
    val keptWeight: Long? = null,
    val notes: String = "",
    val serial: String = "",
    val nit: String = "",
    val day: String,
    val promos: List<String> = emptyList(),
    val discount: Cents = 0,
    val discountReason: String = "",
    val pays: Pays = Pays.LATER,
    val advance: Cents = 0,
    val method: Method = Method.CASH,
    val reference: String = "",
) {
    val pieces: Int get() = garments.values.sum()
    val hasCustomer: Boolean get() = customerId != null
    val hasSomething: Boolean get() = hasCustomer || garments.isNotEmpty() || charges.isNotEmpty()
}

class ReceiveModel(private val core: Core, private val prefs: Prefs, private val ticketId: String?, customerId: String?) : ViewModel() {
    var draft by mutableStateOf(fresh())
        private set

    /** La boleta que se está corrigiendo. */
    var editing by mutableStateOf<Ticket?>(null)
        private set
    var loading by mutableStateOf(ticketId != null)
        private set
    var restored by mutableStateOf(false)
        private set
    private var leftAt = 1
    var saved by mutableStateOf<String?>(null)
        private set
    var saving by mutableStateOf(false)
        private set

    /** Lo que se le cobró a este cliente la última vez, para repetirlo de un toque. */
    var last by mutableStateOf<Ticket?>(null)
        private set
    var suggestedSerial by mutableStateOf<String?>(null)
        private set
    var given by mutableStateOf<Cents?>(null)

    /** Hacia dónde se desliza el paso: solo para la animación. */
    var from by mutableIntStateOf(0)
        private set

    init {
        when {
            ticketId != null -> viewModelScope.launch {
                core.tickets.get(ticketId)?.let {
                    load(it)
                    // Viene de un número repetido: directo a donde se arregla.
                    if (draft.serial.isNotEmpty() && core.tickets.serialProblem(draft.serial, ticketId) != null) draft = draft.copy(step = 3)
                }
                loading = false
            }
            customerId != null -> {
                draft = draft.copy(customerId = customerId, step = 1)
                customerChanged(customerId)
            }
            else -> restore()
        }
        viewModelScope.launch {
            refreshSerial()
            if (ticketId == null && draft.serial.isEmpty()) suggestedSerial?.let { change { copy(serial = it) } }
        }
    }

    private fun fresh() = TicketDraft(newId(), System.currentTimeMillis(), day = Days.today().toString())

    private fun restore() {
        val saved = prefs.draft?.let { runCatching { JSON.decodeFromString<TicketDraft>(it) }.getOrNull() } ?: return
        if (!saved.hasCustomer || System.currentTimeMillis() - saved.startedAt > 12 * 3_600_000L) {
            prefs.draft = null
            return
        }
        // Vuelve en el primer paso, preguntando: quien está enfrente ahora puede ser
        // otro cliente, y abrir directo en la ropa haría anotársela a quien no es.
        // Los números del talonario avanzaron mientras tanto: se vuelve a sugerir.
        draft = saved.copy(step = 0, serial = "", day = Days.today().toString())
        leftAt = maxOf(saved.step, if (saved.charges.isEmpty()) 1 else 2)
        restored = true
        saved.customerId?.let(::customerChanged)
        // Se guardó justo antes de que el teléfono se apagara: ya no está a medias.
        viewModelScope.launch { if (core.tickets.get(saved.ticketId) != null) startOver() }
    }

    fun startOver() {
        prefs.draft = null
        restored = false
        last = null
        given = null
        draft = fresh().copy(serial = suggestedSerial.orEmpty())
    }

    private fun load(ticket: Ticket) {
        editing = ticket
        val catalog = core.catalog.data.value
        val services = catalog.services.associateBy { it.id }
        val options = catalog.options.associateBy { it.id }
        val promotions = catalog.promotions.associateBy { it.id }
        val manual = ticket.discounts.filter { it.promotionId == null || it.promotionId !in promotions }
        val charges = ticket.charges.mapNotNull { line ->
            val service = services[line.serviceTypeId] ?: return@mapNotNull null
            DraftCharge(service.code, line.serviceOptionId?.let { options[it]?.code }, line.quantity, line.amount.takeIf { service.isVariable })
        }
        draft = TicketDraft(
            ticketId = ticket.id,
            startedAt = ticket.order.createdAt,
            step = 1,
            customerId = ticket.order.customerId,
            garments = ticket.garments.groupBy { it.garmentTypeId }.mapValues { (_, lines) -> lines.sumOf { it.quantity } },
            garmentNotes = ticket.garments.mapNotNull { line -> line.notes?.let { line.garmentTypeId to it } }.toMap(),
            charges = charges,
            keptWeight = ticket.order.weightLbs.takeIf { charges.none { it.service == WASH_BY_WEIGHT } },
            notes = ticket.order.observations.orEmpty(),
            serial = ticket.order.bookletSerial.orEmpty(),
            nit = ticket.order.nit.orEmpty(),
            day = ticket.order.orderDate,
            promos = ticket.discounts.mapNotNull { promotions[it.promotionId]?.code },
            discount = manual.sumOf { it.amount },
            discountReason = manual.firstOrNull()?.description.orEmpty(),
        )
        if (charges.isEmpty()) customerChanged(ticket.order.customerId)
    }

    fun change(block: TicketDraft.() -> TicketDraft) {
        draft = draft.block()
        if (ticketId == null) prefs.draft = if (draft.hasSomething) JSON.encodeToString(TicketDraft.serializer(), draft) else null
    }

    fun go(step: Int) {
        from = draft.step
        change { copy(step = step) }
    }

    // -- cliente ---------------------------------------------------------------

    private fun customerChanged(id: String) {
        viewModelScope.launch { last = core.tickets.lastOf(id, except = ticketId ?: draft.ticketId) }
    }

    /** La pantalla pudo quedarse abierta desde anoche: el día es el de quien llega. */
    private fun beginToday() {
        if (editing == null && !draft.hasSomething) draft = draft.copy(startedAt = System.currentTimeMillis(), day = Days.today().toString())
    }

    /** Seguir la boleta que quedó a medias. */
    fun resume() {
        val step = if (restored) leftAt else 1
        restored = false
        go(step)
    }

    fun choose(customer: Customer) {
        // Tocar a otra persona es empezar otra boleta: la ropa que quedó a medias
        // era de alguien más y no puede terminar en esta.
        if (restored && customer.id != draft.customerId) startOver()
        beginToday()
        restored = false
        change { copy(customerId = customer.id, newName = null, newPhone = null, nit = if (editing == null) "" else nit) }
        last = null
        customerChanged(customer.id)
        go(1)
    }

    fun register(name: String, phone: String?) {
        if (restored) startOver()
        beginToday()
        last = null
        change { copy(customerId = newId(), newName = name, newPhone = phone, nit = "") }
        go(1)
    }

    // -- ropa ------------------------------------------------------------------

    fun garment(id: String, count: Int) = change {
        if (count <= 0) copy(garments = garments - id, garmentNotes = garmentNotes - id) else copy(garments = garments + (id to count))
    }

    /** Una prenda sin cuadro propio: suma a [id], y su nombre queda escrito al lado. */
    fun otherGarment(id: String, what: String, count: Int) = change {
        val said = if (count == 1) what else "$count $what"
        val notes = listOfNotNull(garmentNotes[id], said).joinToString(", ").take(500)
        copy(garments = garments + (id to ((garments[id] ?: 0) + count).coerceAtMost(999)), garmentNotes = garmentNotes + (id to notes))
    }

    // -- servicios ---------------------------------------------------------------

    fun quantityOf(service: ServiceType, option: ServiceOption?): Long =
        draft.charges.firstOrNull { it.service == service.code && it.option == option?.code }?.quantity ?: 0

    fun charge(service: ServiceType, option: ServiceOption?, quantity: Long) = change {
        val others = charges.filterNot {
            it.service == service.code && (it.option == option?.code || service.code == HAND_WASH)
        }
        copy(charges = if (quantity <= 0) others else others + DraftCharge(service.code, option?.code, quantity), keptWeight = keptWeight.takeIf { service.code != WASH_BY_WEIGHT })
    }

    fun chargeAmount(service: ServiceType, amount: Cents) = change {
        val others = charges.filterNot { it.service == service.code }
        copy(charges = if (amount <= 0) others else others + DraftCharge(service.code, amount = amount))
    }

    suspend fun refreshSerial() {
        suggestedSerial = core.tickets.suggestedSerial()
    }

    /** Lo de la última vez, sin el peso ni el domicilio: esos cambian siempre. */
    fun repeatable(catalog: CatalogData): List<DraftCharge> {
        val order = catalog.services.withIndex().associate { (index, service) -> service.id to index }
        val services = catalog.services.filter { it.isActive }.associateBy { it.id }
        val options = catalog.options.filter { it.isActive }.associateBy { it.id }
        return last?.charges.orEmpty().sortedBy { order[it.serviceTypeId] ?: 99 }.mapNotNull { line ->
            val service = services[line.serviceTypeId] ?: return@mapNotNull null
            if (service.code == WASH_BY_WEIGHT || service.isVariable) return@mapNotNull null
            val option = line.serviceOptionId?.let { options[it] ?: return@mapNotNull null }
            if (service.isTiered && option == null) return@mapNotNull null
            DraftCharge(service.code, option?.code, line.quantity)
        }
    }

    /** Ponerlo, o quitarlo si ya estaba. Lo que se haya elegido de otros servicios no se toca. */
    fun repeat(lines: List<DraftCharge>, on: Boolean) = change {
        val same = lines.map { it.service }.toSet()
        copy(charges = if (on) charges.filterNot { it.service in same } + lines else charges - lines.toSet())
    }

    // -- cuenta ------------------------------------------------------------------

    fun priced(book: PriceBook): PricedTicket {
        val order = book.services.withIndex().associate { (index, service) -> service.code to index }
        return priceTicket(
            charges = draft.charges.sortedBy { order[it.service] ?: 99 }.map { ChargeDraft(it.service, it.option, it.quantity, it.amount) },
            discounts = discounts(),
            book = book,
            weight = weight(),
            pieces = draft.pieces,
        )
    }

    private fun weight(): Long? = draft.charges.filter { it.service == WASH_BY_WEIGHT }.sumOf { it.quantity }.takeIf { it > 0 } ?: draft.keptWeight

    private fun discounts(): List<DiscountDraft> = draft.promos.map { DiscountDraft.Promo(it) } +
        listOfNotNull(DiscountDraft.Manual(draft.discountReason.trim().ifEmpty { "Descuento" }, draft.discount).takeIf { it.amount > 0 })

    fun advance(total: Cents): Money? {
        val amount = when (draft.pays) {
            Pays.LATER -> 0
            Pays.ALL -> total
            Pays.PART -> draft.advance
        }
        return if (amount <= 0) null else Money(amount, draft.method, draft.reference.trim().ifEmpty { null }.takeIf { draft.method == Method.TRANSFER })
    }

    suspend fun save(book: PriceBook, customerNit: String?) {
        if (saving) return
        saving = true
        try {
            val d = draft
            val priced = priced(book)
            val order = core.catalog.data.value.garments.withIndex().associate { (index, type) -> type.id to index }
            val content = TicketContent(
                customerId = checkNotNull(d.customerId),
                newCustomer = d.newName?.let { it to d.newPhone },
                day = d.day,
                serial = d.serial.trim().ifEmpty { null },
                nit = d.nit.trim().uppercase().ifEmpty { customerNit },
                weight = weight(),
                notes = d.notes.trim().ifEmpty { null },
                garments = d.garments.entries.sortedBy { order[it.key] ?: 999 }.map { (id, count) -> Triple(id, count, d.garmentNotes[id]) },
                charges = d.charges.map { ChargeDraft(it.service, it.option, it.quantity, it.amount) },
                discounts = discounts(),
                priced = priced,
            )
            val before = editing
            if (before != null) core.tickets.update(before, content) else core.tickets.create(d.ticketId, content, advance(priced.total))
            if (before == null) prefs.draft = null
            saved = d.ticketId
        } finally {
            saving = false
        }
    }
}
