package gt.lavaliente.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import gt.lavaliente.app.R
import gt.lavaliente.app.core.Cents
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.capitalized
import gt.lavaliente.app.core.phoneLabel
import gt.lavaliente.app.core.quetzales
import gt.lavaliente.app.data.Money
import gt.lavaliente.app.data.db.Method
import gt.lavaliente.app.data.db.Stage
import gt.lavaliente.app.data.db.Ticket
import gt.lavaliente.app.ui.LocalAccess
import gt.lavaliente.app.ui.LocalCore
import gt.lavaliente.app.ui.LocalNav
import gt.lavaliente.app.ui.icons.GarmentIcon
import gt.lavaliente.app.ui.kit.Amount
import gt.lavaliente.app.ui.kit.Ask
import gt.lavaliente.app.ui.kit.BigButton
import gt.lavaliente.app.ui.kit.Empty
import gt.lavaliente.app.ui.kit.Field
import gt.lavaliente.app.ui.kit.Gutter
import gt.lavaliente.app.ui.kit.IconChip
import gt.lavaliente.app.ui.kit.Loading
import gt.lavaliente.app.ui.kit.LocalNotices
import gt.lavaliente.app.ui.kit.Note
import gt.lavaliente.app.ui.kit.Page
import gt.lavaliente.app.ui.kit.Panel
import gt.lavaliente.app.ui.kit.QuietButton
import gt.lavaliente.app.ui.kit.Rule
import gt.lavaliente.app.ui.kit.Stepper
import gt.lavaliente.app.ui.kit.Tag
import gt.lavaliente.app.ui.live
import gt.lavaliente.app.ui.theme.Tone
import gt.lavaliente.app.ui.theme.Type

/**
 * Entregar una bolsa: que vaya completa, que quede pagada, listo.
 *
 * Lo normal es un solo toque. Lo que se sale de lo normal —falta una prenda, no
 * trae todo el dinero— está ahí mismo, sin estorbar.
 */
@Composable
fun HandScreen(ticketId: String) {
    val core = LocalCore.current
    val nav = LocalNav.current
    val ticket by remember(ticketId) { core.tickets.one(ticketId) }.live(core.tickets.known(ticketId))
    // Cuando se entrega, la boleta cambia bajo la pantalla que se está cerrando.
    var last by remember { mutableStateOf<Ticket?>(null) }
    if (ticket?.stage?.isOpen == true) last = ticket
    val shown = last
    when {
        shown != null && shown.needsServices -> Page(
            "Entregar", { nav.back() },
            bottom = { BigButton("Poner servicios", { nav.open(AssignRoute(shown.id)) }, icon = R.drawable.f_mano) },
        ) {
            Empty(
                R.drawable.f_mano, "Falta decir qué se le hizo",
                "La ropa de ${shown.name} se recibió sin servicios, así que todavía no tiene total. Ponéselos y volvés aquí para cobrar.",
            )
        }
        shown != null -> Hand(shown)
        ticket == null -> Page("Entregar", { nav.back() }) { Loading() }
        else -> Page("Entregar", { nav.back() }) {
            Empty(R.drawable.f_listo, "Esta boleta ya se entregó", "Podés ver el detalle o corregirla si fue un error.") {
                QuietButton("Ver la boleta", {
                    nav.replace(TicketRoute(ticketId))
                })
            }
        }
    }
}

@Composable
private fun Hand(ticket: Ticket) {
    val core = LocalCore.current
    val nav = LocalNav.current
    val access = LocalAccess.current
    val notices = LocalNotices.current
    val catalog by core.catalog.data.live(core.catalog.data.value)

    val owed = ticket.balance.coerceAtLeast(0)
    // Con dinero de más, primero se mira si el vuelto ya se dio: ofrecerlo dos veces es perderlo.
    val already = remember(ticket.id) { core.tickets.changeGiven(ticket) }.live(if (ticket.balance < 0) null else 0L).value ?: return Loading()
    val refund = (-ticket.balance - already).coerceAtLeast(0)
    var method by rememberSaveable { mutableStateOf(Method.CASH) }
    var reference by rememberSaveable { mutableStateOf("") }
    var given by rememberSaveable { mutableStateOf<Long?>(null) }
    var partial by rememberSaveable { mutableLongStateOf(-1L) }
    var missing by rememberSaveable { mutableStateOf(mapOf<String, Int>()) }
    var counting by rememberSaveable { mutableStateOf(false) }
    var askAmount by rememberSaveable { mutableStateOf(false) }
    var askUnfinished by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    val paysNow: Cents = if (partial >= 0) partial else owed
    val leaves = owed - paysNow
    val canLend = access.can("orders.deliver_unpaid")
    val canCollect = access.can("orders.collect_payment")
    val money = if (paysNow > 0) Money(paysNow, method, reference.trim().ifEmpty { null }) else null

    fun leave(text: String, undo: gt.lavaliente.app.data.sync.UndoToken?) {
        nav.backPast(DeliverRoute)
        notices.done(text, undo)
    }

    fun deliver() {
        if (busy) return
        busy = true
        notices.attempt({ busy = false }) {
            val returned = missing.filterValues { it > 0 }.mapValues { (type, gone) -> ticket.garments.first { it.garmentTypeId == type }.quantity - gone }
            val done = core.tickets.deliver(ticket, money, returned, refund)
            val said = when {
                money != null -> "Boleta ${ticket.folio} entregada. Cobraste ${money.amount.quetzales()}."
                refund > 0 -> "Boleta ${ticket.folio} entregada. Diste ${refund.quetzales()} de vuelto."
                else -> "Boleta ${ticket.folio} entregada."
            }
            leave(said, done.undo)
        }
    }

    fun onlyPay() {
        if (busy || money == null) return
        busy = true
        notices.attempt({ busy = false }) {
            val done = core.tickets.pay(ticket, money)
            leave("${ticket.name} abonó ${money.amount.quetzales()}. La ropa sigue aquí.", done.undo)
        }
    }

    Page(
        "Entregar", { nav.back() },
        bottom = {
            val change = given?.takeIf { method == Method.CASH && partial < 0 }?.minus(owed)?.takeIf { it > 0 }
            if (leaves > 0 && !canLend) {
                Note("Para entregar tiene que quedar pagada. Podés recibir el abono y guardar la ropa.")
                BigButton("Recibir abono de ${paysNow.quetzales()}", ::onlyPay, enabled = paysNow > 0 && canCollect, busy = busy)
            } else {
                BigButton(
                    when {
                        refund > 0 -> "Dar ${refund.quetzales()} de vuelto y entregar"
                        paysNow > 0 && leaves > 0 -> "Cobrar ${paysNow.quetzales()} y entregar\nQueda debiendo ${leaves.quetzales()}"
                        paysNow > 0 -> "Cobrar ${paysNow.quetzales()} y entregar"
                        leaves > 0 -> "Entregar debiendo ${leaves.quetzales()}"
                        else -> "Entregar"
                    } + if (change != null) "\nVuelto: ${change.quetzales()}" else "",
                    { if (ticket.stage == Stage.READY) deliver() else askUnfinished = true },
                    color = if (leaves > 0) Tone.Ambar else Tone.Magenta, icon = R.drawable.ic_check, busy = busy,
                )
            }
        },
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tag(ticket, height = 78.dp, on = Tone.Fondo)
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(ticket.name, style = Type.Title, maxLines = 2)
                    Text(
                        listOfNotNull(ticket.phone?.let(::phoneLabel), "recibida ${whenReceived(ticket, Days.today())}").joinToString(", ").capitalized(),
                        style = Type.Small, color = Tone.Gris,
                    )
                }
            }
            if (ticket.stage != Stage.READY) {
                Note("Esta ropa está marcada como «${ticket.stage.label.lowercase()}».", icon = R.drawable.f_canasta)
            }
            ticket.order.observations?.takeIf(String::isNotBlank)?.let { Note(it, icon = R.drawable.f_nota, color = Tone.Tinta, soft = Tone.Blanco) }

            Panel(padding = PaddingValues(18.dp)) {
                if (owed > 0) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(if (ticket.paid > 0) "Le falta pagar" else "Tiene que pagar", Modifier.weight(1f).padding(bottom = 6.dp), style = Type.Head)
                        Text(owed.quetzales(), style = Type.Huge, color = Tone.Ambar)
                    }
                    if (ticket.paid > 0) Text("Total ${ticket.order.total.quetzales()}, ya dejó ${ticket.paid.quetzales()}", style = Type.Small, color = Tone.Gris)
                } else if (refund > 0) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("Hay que devolverle", Modifier.weight(1f).padding(bottom = 6.dp), style = Type.Head)
                        Text(refund.quetzales(), style = Type.Huge, color = Tone.Cielo)
                    }
                    Text("Dejó ${ticket.paid.quetzales()} y salió ${ticket.order.total.quetzales()}. Se anota como salida de la caja.", style = Type.Small, color = Tone.Gris)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconChip(R.drawable.ic_check, Tone.VerdeSoft, 48.dp, Tone.Verde)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Ya está pagada", style = Type.Title, color = Tone.Verde)
                            Text("${ticket.order.total.quetzales()} en total", style = Type.Small, color = Tone.Gris)
                        }
                    }
                }
            }

            if (owed > 0 && canCollect) {
                if (partial >= 0) {
                    Panel(padding = PaddingValues(16.dp)) {
                        Amount("Paga ahora", paysNow.quetzales(), strong = true)
                        Amount("Queda debiendo", leaves.quetzales(), color = Tone.Ambar)
                    }
                }
                if (paysNow > 0) {
                    MethodPicker(method, { method = it })
                    if (method == Method.CASH) {
                        if (partial < 0) ChangeHelper(owed, given, { given = it })
                    } else {
                        Field(reference, { reference = it.take(80) }, "Número de transferencia", placeholder = "Si lo tenés a mano")
                    }
                }
                if (partial < 0) {
                    BackLink("Paga solo una parte", { askAmount = true })
                } else {
                    BackLink("Mejor paga todo", { partial = -1 })
                }
            }

            if (ticket.garments.isNotEmpty()) {
                Panel {
                    Row(
                        Modifier.fillMaxWidth().clickable { counting = !counting }.heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Van ${piecesLabel(ticket.pieces - missing.values.sum())}", style = Type.Head)
                            Text(if (missing.values.any { it > 0 }) "Falta ${missing.values.sum()}. Queda anotado." else "Contalas antes de entregar", style = Type.Small, color = if (missing.values.any { it > 0 }) Tone.Ambar else Tone.Gris)
                        }
                        Text(if (counting) "Listo" else "Falta algo", style = Type.Strong, color = Tone.Magenta)
                    }
                    ticket.garments.forEach { line ->
                        Rule()
                        val name = catalog.garmentName(line.garmentTypeId)
                        val gone = missing[line.garmentTypeId] ?: 0
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            GarmentIcon(name, 38.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(name, style = Type.Strong)
                                line.notes?.let { Text(it, style = Type.Small, color = Tone.Gris) }
                            }
                            if (counting) {
                                Stepper(line.quantity - gone, { missing = missing + (line.garmentTypeId to line.quantity - it) }, max = line.quantity)
                            } else {
                                Text("${line.quantity - gone}", style = Type.Title, color = if (gone > 0) Tone.Ambar else Tone.Tinta, textAlign = TextAlign.End)
                            }
                        }
                    }
                }
            }
        }
    }

    if (askAmount) {
        MoneySheet("¿Cuánto paga ahora?", { askAmount = false }, "Usar esta cantidad", max = owed, maxMessage = "Solo debe ${owed.quetzales()}.") { partial = it }
        // Entregar sin cobrar nada es la misma pregunta con respuesta cero.
    }
    if (askUnfinished) {
        Ask(
            "¿Entregar aunque diga «${ticket.stage.label.lowercase()}»?",
            "Si la ropa ya está limpia y completa, seguí. No hace falta marcarla como lista.",
            "Sí, entregar", ::deliver, { askUnfinished = false }, no = "Todavía no", color = Tone.Magenta, icon = R.drawable.f_bolsa,
        )
    }
}
