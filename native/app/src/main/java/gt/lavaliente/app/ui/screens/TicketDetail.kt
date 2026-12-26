package gt.lavaliente.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import gt.lavaliente.app.R
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.capitalized
import gt.lavaliente.app.core.friendly
import gt.lavaliente.app.core.phoneLabel
import gt.lavaliente.app.core.quantity
import gt.lavaliente.app.core.quetzales
import gt.lavaliente.app.core.said
import gt.lavaliente.app.data.Money
import gt.lavaliente.app.data.db.Method
import gt.lavaliente.app.data.db.OrderPayment
import gt.lavaliente.app.data.db.Stage
import gt.lavaliente.app.data.db.Ticket
import gt.lavaliente.app.data.db.chargeLabel
import gt.lavaliente.app.domain.debtMessage
import gt.lavaliente.app.domain.forgottenMessage
import gt.lavaliente.app.domain.readyMessage
import gt.lavaliente.app.domain.receiptMessage
import gt.lavaliente.app.ui.LocalAccess
import gt.lavaliente.app.ui.LocalContainer
import gt.lavaliente.app.ui.LocalCore
import gt.lavaliente.app.ui.LocalNav
import gt.lavaliente.app.ui.LocalToday
import gt.lavaliente.app.ui.dial
import gt.lavaliente.app.ui.icons.GarmentIcon
import gt.lavaliente.app.ui.kit.Amount
import gt.lavaliente.app.ui.kit.Ask
import gt.lavaliente.app.ui.kit.BigButton
import gt.lavaliente.app.ui.kit.Choice
import gt.lavaliente.app.ui.kit.Empty
import gt.lavaliente.app.ui.kit.Field
import gt.lavaliente.app.ui.kit.Gutter
import gt.lavaliente.app.ui.kit.IconAction
import gt.lavaliente.app.ui.kit.LinkRow
import gt.lavaliente.app.ui.kit.Loading
import gt.lavaliente.app.ui.kit.LocalNotices
import gt.lavaliente.app.ui.kit.Note
import gt.lavaliente.app.ui.kit.Page
import gt.lavaliente.app.ui.kit.Panel
import gt.lavaliente.app.ui.kit.QuietButton
import gt.lavaliente.app.ui.kit.Rule
import gt.lavaliente.app.ui.kit.Sheet
import gt.lavaliente.app.ui.kit.Tag
import gt.lavaliente.app.ui.kit.color
import gt.lavaliente.app.ui.live
import gt.lavaliente.app.ui.theme.Tone
import gt.lavaliente.app.ui.theme.Type
import kotlinx.coroutines.flow.map

/** Todo sobre una boleta, y todo lo que se le puede hacer. */
@Composable
fun TicketScreen(ticketId: String, pay: Boolean = false) {
    val core = LocalCore.current
    val nav = LocalNav.current
    val access = LocalAccess.current
    val notices = LocalNotices.current
    val context = LocalContext.current
    val finished = LocalFinished.current
    // Una lista de cero o una: vacía es «ya no existe», y sin lista es «todavía no se ha leído».
    val found = remember(ticketId) { core.tickets.one(ticketId).map(::listOfNotNull) }.live(core.tickets.known(ticketId)?.let(::listOf)).value
    val ticket = found?.firstOrNull()
    val catalog by core.catalog.data.live(core.catalog.data.value)
    val outbox by core.db.outbox().all().live(emptyList())
    var paying by rememberSaveable { mutableStateOf(pay) }
    var messaging by rememberSaveable { mutableStateOf(false) }
    var cancelling by rememberSaveable { mutableStateOf(false) }
    var returning by rememberSaveable { mutableStateOf(false) }
    var voiding by remember { mutableStateOf<OrderPayment?>(null) }

    if (ticket == null) {
        Page("Boleta", { nav.back() }) {
            if (found == null) Loading() else Empty(R.drawable.f_cuenta, "Esta boleta ya no está", "Puede que se haya quitado al ponerse al día con el sistema.")
        }
        return
    }
    val today = LocalToday.current
    val stage = ticket.stage
    val stuck = outbox.firstOrNull { it.rootId == ticket.id && it.state == "stuck" }
    val already by remember(ticket.id) { core.tickets.changeGiven(ticket) }.live(0L)

    val canAssign = ticket.needsServices && access.can("orders.update")

    fun move(to: Stage) {
        if (to == Stage.READY && ticket.needsServices) return nav.open(AssignRoute(ticket.id, finish = true))
        notices.attempt {
            if (to == Stage.READY) return@attempt finish(core, notices, finished, ticket)
            val done = core.tickets.move(ticket, to)
            notices.done("Boleta ${ticket.folio}: ${to.label.lowercase()}", done.undo)
        }
    }

    Page(
        "Boleta ${ticket.folio}", { nav.back() },
        trailing = { ticket.phone?.let { phone -> IconAction(R.drawable.f_llamar, "Llamar a ${ticket.name}", Tone.Cielo) { context.dial(phone) } } },
        bottom = when {
            canAssign -> ({ BigButton("Poner servicios", { nav.open(AssignRoute(ticket.id)) }, icon = R.drawable.f_mano) })
            stage.isOpen && access.can("orders.deliver") -> ({ BigButton("Entregar", { nav.open(HandRoute(ticket.id)) }, icon = R.drawable.ic_check) })
            else -> null
        },
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tag(ticket, height = 78.dp, on = Tone.Fondo)
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(ticket.name, style = Type.Title, maxLines = 2)
                    Text(
                        listOfNotNull(ticket.phone?.let(::phoneLabel), ticket.order.nit?.let { "NIT $it" }).joinToString(", ").ifEmpty { "Sin teléfono" },
                        style = Type.Small, color = Tone.Gris,
                    )
                }
            }

            if (stuck != null) {
                Note("Esta boleta tiene un cambio que el sistema no aceptó.", icon = R.drawable.f_error, color = Tone.Rojo, soft = Tone.RojoSoft) {
                    QuietButton("Resolver", { nav.open(PendingRoute) })
                }
            }

            when (stage) {
                Stage.CANCELLED -> Note(
                    "Anulada ${ticket.order.cancelledAt?.let { Days.of(it).said(today) } ?: ""}: ${ticket.order.cancelReason ?: "sin motivo"}",
                    icon = R.drawable.f_error, color = Tone.Rojo, soft = Tone.RojoSoft,
                )
                Stage.DELIVERED -> Note(
                    "Se entregó ${ticket.order.deliveredAt?.let { "${Days.of(it).said(today)} a las ${Days.timeOf(it).friendly()}" } ?: ""}.",
                    icon = R.drawable.f_listo, color = Tone.Verde, soft = Tone.VerdeSoft,
                )
                else -> if (access.can("orders.update")) {
                    Text("¿Cómo va?", style = Type.Head)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(Stage.RECEIVED, Stage.WASHING, Stage.READY).forEach { step ->
                            Choice(step.label, stage == step, { if (stage != step) move(step) }, Modifier.weight(1f))
                        }
                    }
                }
            }

            Panel(padding = PaddingValues(16.dp)) {
                if (ticket.needsServices) {
                    Text("Sin servicios todavía", style = Type.Head)
                    Text("El total sale cuando se diga qué se le hace.", style = Type.Small, color = Tone.Gris)
                } else {
                    ticket.charges.forEach { line ->
                        Amount(chargeLabel(line.description, line.quantity), line.amount.quetzales())
                    }
                    ticket.discounts.forEach { Amount(it.description, "-${it.amount.quetzales()}", color = Tone.Verde) }
                    Rule(Modifier.padding(vertical = 8.dp))
                    Amount("Total", ticket.order.total.quetzales(), strong = true)
                }
                ticket.payments.sortedBy { it.paidAt }.forEach { payment ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Amount(
                            "${if (payment.isAdvance) "Dejó" else "Pagó"} ${Days.of(payment.paidAt).said(today)}, ${Method.of(payment.method).label.lowercase()}",
                            (if (ticket.needsServices) "" else "-") + payment.amount.quetzales(), Modifier.weight(1f),
                        )
                        if (Days.of(payment.paidAt) == today && access.can("orders.collect_payment") && stage != Stage.CANCELLED) {
                            IconAction(R.drawable.ic_close, "Quitar este pago", Tone.Rojo) { voiding = payment }
                        }
                    }
                }
                if (already > 0) Amount("Se le dio de vuelto", already.quetzales())
                if (stage != Stage.CANCELLED && !ticket.needsServices) {
                    val refund = -ticket.balance - already
                    when {
                        ticket.balance > 0 -> Amount("Debe", ticket.balance.quetzales(), strong = true, color = Tone.Ambar)
                        refund > 0 && stage.isOpen -> Amount("Hay que devolverle", refund.quetzales(), strong = true, color = Tone.Cielo)
                        else -> Amount("Ya está pagada", "Q0", strong = true, color = Tone.Verde)
                    }
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), maxItemsInEachRow = 2) {
                val collects = ticket.balance > 0 && stage != Stage.CANCELLED && access.can("orders.collect_payment")
                if (collects) {
                    QuietButton(if (stage == Stage.DELIVERED) "Cobrar" else "Recibir abono", { paying = true }, Modifier.weight(1f), Tone.Magenta, R.drawable.f_billete)
                }
                if (stage != Stage.CANCELLED) {
                    QuietButton(if (collects) "WhatsApp" else "Mandar WhatsApp", { messaging = true }, Modifier.weight(1f), Tone.Verde, R.drawable.f_chat)
                }
            }

            if (ticket.garments.isNotEmpty() || !ticket.order.observations.isNullOrBlank()) {
                Panel(padding = PaddingValues(16.dp)) {
                    if (ticket.garments.isNotEmpty()) Text(piecesLabel(ticket.pieces).capitalized(), style = Type.Head)
                    ticket.garments.forEach { line ->
                        val gone = line.quantityDelivered?.let { line.quantity - it } ?: 0
                        val name = catalog.garmentName(line.garmentTypeId)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GarmentIcon(name, 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Amount(
                                name + (line.notes?.let { " ($it)" } ?: ""),
                                if (gone > 0) "${line.quantity}, faltó $gone" else "${line.quantity}",
                                color = if (gone > 0) Tone.Ambar else Tone.Tinta,
                            )
                        }
                    }
                    ticket.order.weightLbs?.let { Amount("Peso", "${it.quantity()} lb") }
                    ticket.order.observations?.takeIf(String::isNotBlank)?.let {
                        Rule(Modifier.padding(vertical = 8.dp))
                        Text(it, style = Type.Body)
                    }
                }
            }

            Panel {
                LinkRow(
                    R.drawable.f_cliente, ticket.name, { nav.open(CustomerRoute(ticket.order.customerId)) },
                    "Ver sus otras boletas",
                )
                val canEdit = stage.isOpen && access.can("orders.update") && (stage != Stage.READY || access.can("orders.update_ready"))
                if (canEdit) {
                    Rule()
                    LinkRow(R.drawable.f_lapiz, "Corregir la boleta", { nav.open(ReceiveRoute(ticketId = ticket.id)) }, "Prendas, servicios, cliente o número")
                }
                if (stage == Stage.DELIVERED && access.can("orders.deliver") && ticket.order.deliveredAt?.let { Days.of(it) == today } == true) {
                    Rule()
                    LinkRow(
                        R.drawable.f_regreso, "No era esta", { returning = true }, "Regresar la ropa al estante",
                    )
                }
                if (stage.isOpen && access.can("orders.cancel")) {
                    Rule()
                    LinkRow(R.drawable.f_basura, "Anular la boleta", { cancelling = true }, "El cliente se arrepintió o se anotó mal")
                }
            }
            Text(
                "Recibida ${ticket.day.said(today)} a las ${Days.timeOf(ticket.order.createdAt).friendly()}${whoReceived(ticket)?.let { " por $it" } ?: ""}",
                style = Type.Small, color = Tone.Gris,
            )
        }
    }

    if (paying) PaySheet(ticket) { paying = false }
    if (messaging) MessageSheet(ticket) { messaging = false }
    if (cancelling) CancelSheet(ticket) { cancelling = false }
    if (returning) {
        val takenToday = ticket.payments.filter { !it.isAdvance && Days.of(it.paidAt) == today }
        ReturnSheet(ticket, takenToday, already) { returning = false }
    }
    voiding?.let { payment ->
        Ask(
            "¿Quitar el pago de ${payment.amount.quetzales()}?", "Hacelo solo si se anotó por error. La boleta vuelve a deber esa cantidad.",
            "Quitar el pago", {
                notices.attempt {
                    val done = core.tickets.voidPayment(ticket, payment)
                    notices.done("Pago de ${payment.amount.quetzales()} quitado.", done.undo)
                }
            }, { voiding = null }, icon = R.drawable.f_monedas,
        )
    }
}

@Composable
private fun whoReceived(ticket: Ticket): String? {
    val core = LocalCore.current
    val me = LocalContainer.current.sessions.profile
    val id = ticket.order.receivedById ?: return null
    if (id == me?.id) return "vos"
    return core.staff.employees.value.firstOrNull { it.userId == id }?.fullName
}

@Composable
private fun PaySheet(ticket: Ticket, onClose: () -> Unit) {
    val core = LocalCore.current
    val notices = LocalNotices.current
    var amount by rememberSaveable { mutableStateOf(ticket.balance) }
    var method by rememberSaveable { mutableStateOf(Method.CASH) }
    var reference by rememberSaveable { mutableStateOf("") }
    var typing by rememberSaveable { mutableStateOf(false) }
    Sheet("¿Cuánto paga?", onClose) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Choice("Todo: ${ticket.balance.quetzales()}", amount == ticket.balance, { amount = ticket.balance }, Modifier.weight(1f))
            Choice(if (amount == ticket.balance) "Una parte" else amount.quetzales(), amount != ticket.balance, { typing = true }, Modifier.weight(1f))
        }
        MethodPicker(method, { method = it })
        if (method == Method.TRANSFER) Field(reference, { reference = it.take(80) }, "Número de transferencia", placeholder = "Si lo tenés a mano")
        BigButton("Cobrar ${amount.quetzales()}", {
            onClose()
            notices.attempt {
                val done = core.tickets.pay(ticket, Money(amount, method, reference.trim().ifEmpty { null }))
                notices.done("Cobraste ${amount.quetzales()} de la boleta ${ticket.folio}.", done.undo)
            }
        })
    }
    if (typing) {
        MoneySheet("¿Cuánto paga ahora?", { typing = false }, "Usar esta cantidad", max = ticket.balance, maxMessage = "Solo debe ${ticket.balance.quetzales()}.") { amount = it }
    }
}

@Composable
private fun MessageSheet(ticket: Ticket, onClose: () -> Unit) {
    val core = LocalCore.current
    val prefs = LocalContainer.current.prefs
    Sheet("¿Qué le querés mandar?", onClose) {
        // Lista ya no es «el comprobante»: lo que toca es decirle qué se le hizo y cuánto es.
        if (ticket.stage != Stage.READY) {
            WhatsAppButton(
                if (ticket.stage.isOpen) "Que recibimos su ropa, sin precios" else "El comprobante, con lo que pagó",
                ticket.phone, { receiptMessage(ticket, core.catalog::garmentName) }, Modifier.fillMaxWidth(), onClose,
            )
        } else {
            WhatsAppButton("Que ya está lista, con el total", ticket.phone, { readyMessage(ticket) }, Modifier.fillMaxWidth()) {
                prefs.markNotified(ticket.id)
                onClose()
            }
        }
        if (ticket.stage.isOpen && ticket.age(Days.today()) >= FORGOTTEN_DAYS) {
            WhatsAppButton("Que todavía tenemos su ropa", ticket.phone, { forgottenMessage(ticket) }, Modifier.fillMaxWidth(), onClose)
        }
        if (ticket.stage == Stage.DELIVERED && ticket.balance > 0) {
            WhatsAppButton("Que le quedó saldo", ticket.phone, { debtMessage(listOf(ticket)) }, Modifier.fillMaxWidth(), onClose)
        }
        if (ticket.phone == null) Text("Este cliente no tiene teléfono: vas a poder elegir a quién mandárselo.", style = Type.Small, color = Tone.Gris)
    }
}

private val REASONS = listOf("El cliente se arrepintió", "Se anotó dos veces", "Era de otro cliente", "Estaba mal anotada")

@Composable
private fun CancelSheet(ticket: Ticket, onClose: () -> Unit) {
    val core = LocalCore.current
    val nav = LocalNav.current
    val notices = LocalNotices.current
    var reason by rememberSaveable { mutableStateOf("") }
    var other by rememberSaveable { mutableStateOf(false) }
    var back by rememberSaveable { mutableStateOf<Boolean?>(null) }
    Sheet("¿Por qué se anula?", onClose) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            REASONS.forEach { Choice(it, reason == it && !other, { reason = it; other = false }) }
            Choice("Otro motivo", other, { other = true; reason = "" })
        }
        if (other) {
            val typing = remember { FocusRequester() }
            LaunchedEffect(Unit) { typing.requestFocus() }
            Field(reason, { reason = it.take(300) }, "Motivo", single = false, focus = typing)
        }
        if (ticket.paid > 0) {
            Text("Ya había pagado ${ticket.paid.quetzales()}. ¿Qué pasó con ese dinero?", style = Type.Strong)
            Choice("Se lo devolvemos", back == true, { back = true }, Modifier.fillMaxWidth())
            Choice("Se queda en la caja", back == false, { back = false }, Modifier.fillMaxWidth())
        }
        BigButton(
            "Anular la boleta ${ticket.folio}",
            {
                onClose()
                notices.attempt {
                    val done = core.tickets.cancel(ticket, reason.trim(), back == true)
                    nav.back()
                    notices.done("Boleta ${ticket.folio} anulada.", done.undo)
                }
            },
            color = Tone.Rojo, enabled = reason.trim().length >= 3 && (ticket.paid == 0L || back != null),
        )
    }
}

@Composable
private fun ReturnSheet(ticket: Ticket, payments: List<OrderPayment>, change: Long, onClose: () -> Unit) {
    val core = LocalCore.current
    val notices = LocalNotices.current
    val money = payments.sumOf { it.amount }
    fun go(withMoney: Boolean) {
        onClose()
        notices.attempt {
            core.tickets.takeBack(ticket, if (withMoney) payments else emptyList())
            notices.say("La boleta ${ticket.folio} volvió al estante.")
        }
    }
    Sheet("¿La ropa sigue aquí?", onClose) {
        Text("La boleta ${ticket.folio} vuelve a estar lista para entregar.", style = Type.Body, color = Tone.Gris)
        if (money > 0) {
            Text("Al entregarla se cobraron ${money.quetzales()}.", style = Type.Strong)
            BigButton("Regresarla y quitar el cobro", { go(true) })
            QuietButton("Regresarla, pero sí pagó", { go(false) }, Modifier.fillMaxWidth())
        } else {
            BigButton("Regresarla al estante", { go(false) })
        }
        if (change > 0) Text("Los ${change.quetzales()} de vuelto quedan anotados. Al volver a entregarla no se dan otra vez.", style = Type.Small, color = Tone.Gris)
        QuietButton("Mejor no", onClose, Modifier.fillMaxWidth())
    }
}
