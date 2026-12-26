package gt.lavaliente.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import gt.lavaliente.app.Core
import gt.lavaliente.app.R
import gt.lavaliente.app.core.firstName
import gt.lavaliente.app.core.quetzales
import gt.lavaliente.app.core.whatsappNumber
import gt.lavaliente.app.data.db.Stage
import gt.lavaliente.app.data.db.Ticket
import gt.lavaliente.app.data.db.chargeLabel
import gt.lavaliente.app.domain.readyMessage
import gt.lavaliente.app.ui.LocalContainer
import gt.lavaliente.app.ui.LocalCore
import gt.lavaliente.app.ui.LocalNav
import gt.lavaliente.app.ui.kit.Amount
import gt.lavaliente.app.ui.kit.BigButton
import gt.lavaliente.app.ui.kit.Empty
import gt.lavaliente.app.ui.kit.Loading
import gt.lavaliente.app.ui.kit.LocalNotices
import gt.lavaliente.app.ui.kit.Note
import gt.lavaliente.app.ui.kit.Notices
import gt.lavaliente.app.ui.kit.Page
import gt.lavaliente.app.ui.kit.Panel
import gt.lavaliente.app.ui.kit.QuietButton
import gt.lavaliente.app.ui.kit.Rule
import gt.lavaliente.app.ui.kit.Sheet
import gt.lavaliente.app.ui.kit.Tag
import gt.lavaliente.app.ui.live
import gt.lavaliente.app.ui.theme.Tone
import gt.lavaliente.app.ui.theme.Type
import gt.lavaliente.app.ui.whatsapp

/**
 * Decir qué se le hace a la ropa que solo se recibió.
 *
 * Es el paso de servicios de «Recibir ropa», solo: la boleta ya tiene dueño, prendas
 * y número. Quien venía de tocar «Ya está lista» termina aquí mismo.
 */
@Composable
fun AssignScreen(ticketId: String, finish: Boolean) {
    val core = LocalCore.current
    val nav = LocalNav.current
    val notices = LocalNotices.current
    val finished = LocalFinished.current
    val prefs = LocalContainer.current.prefs
    val model = viewModel { ReceiveModel(core, prefs, ticketId, null) }
    val question = if (finish) "¿Qué se le hizo?" else "¿Qué le hacemos?"
    val ticket = model.editing
    if (ticket == null || !ticket.stage.isOpen) {
        Page(question, { nav.back() }) {
            if (model.loading) Loading() else Empty(R.drawable.f_cuenta, "Esta boleta ya no está aquí", "Puede que se haya entregado o anulado desde otro teléfono.")
        }
        return
    }
    val catalog by core.catalog.data.live(core.catalog.data.value)
    val draft = model.draft
    val book = remember(catalog, draft.day) { catalog.book(draft.day) }
    val priced = remember(draft, book) { model.priced(book) }

    fun save() = notices.attempt {
        model.save(book, null)
        val now = checkNotNull(core.tickets.get(ticketId))
        nav.back()
        if (finish) finish(core, notices, finished, now) else notices.say("Boleta ${now.folio}: el total es ${now.order.total.quetzales()}.")
    }

    Page(
        question, { nav.back() },
        bottom = {
            if (priced.blockers.isNotEmpty()) Note(priced.blockers.first())
            BigButton(
                when {
                    !priced.hasServices -> if (finish) "Tocá lo que se le hizo" else "Tocá lo que se le hace"
                    finish -> "Marcar lista, total ${priced.total.quetzales()}"
                    else -> "Guardar, total ${priced.total.quetzales()}"
                },
                ::save, enabled = priced.canSave && priced.hasServices, busy = model.saving, icon = R.drawable.ic_check.takeIf { priced.hasServices },
            )
        },
    ) {
        ServiceStep(
            model, catalog, book, priced,
            before = {
                Panel(padding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Tag(ticket)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(ticket.name, style = Type.Head, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                ticket.garments.joinToString(", ") { "${catalog.garmentName(it.garmentTypeId)}: ${it.quantity}" }.ifEmpty { "No se contaron las prendas" },
                                style = Type.Small, color = Tone.Gris,
                            )
                        }
                    }
                }
                ticket.order.observations?.takeIf(String::isNotBlank)?.let { Note(it, icon = R.drawable.f_nota, color = Tone.Tinta, soft = Tone.Blanco) }
            },
            after = { Promos(model, book, priced) },
        )
    }
}

/** La boleta que se acaba de marcar como lista. Vive arriba de las pantallas: la
 *  boleta se va de la lista en que estaba, y con ella se iría la pregunta. */
class Finished {
    var ticketId by mutableStateOf<String?>(null)
}

val LocalFinished = staticCompositionLocalOf { Finished() }

/** Marcarla lista y, si hay a quién, ofrecer avisarle con lo que se hizo y el total. */
suspend fun finish(core: Core, notices: Notices, finished: Finished, ticket: Ticket) {
    val done = core.tickets.move(ticket, Stage.READY)
    if (whatsappNumber(ticket.phone) != null) {
        notices.clear()
        finished.ticketId = ticket.id
    } else {
        notices.done("Boleta ${ticket.folio}: ya está lista", done.undo)
    }
}

/** ¡Lista! Lo que sigue es que el cliente lo sepa, con qué se le hizo y cuánto es. */
@Composable
fun FinishedSheet() {
    val finished = LocalFinished.current
    val id = finished.ticketId ?: return
    val core = LocalCore.current
    val notices = LocalNotices.current
    val context = LocalContext.current
    val prefs = LocalContainer.current.prefs
    val ticket = remember(id) { core.tickets.one(id) }.live(core.tickets.known(id)).value ?: return
    fun close() {
        finished.ticketId = null
    }
    Sheet("La boleta ${ticket.folio} está lista", ::close, icon = R.drawable.f_doblada) {
        Text("¿Le avisamos a ${firstName(ticket.name)}? Le llega esto:", style = Type.Strong)
        Panel(padding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), fill = Tone.Fondo) {
            ticket.charges.forEach { Text(chargeLabel(it.description, it.quantity), Modifier.padding(vertical = 3.dp), style = Type.Body) }
            ticket.discounts.forEach { Amount(it.description, "-${it.amount.quetzales()}", color = Tone.Verde) }
            Rule(Modifier.padding(vertical = 6.dp))
            Amount("Total", ticket.order.total.quetzales(), strong = true)
            if (ticket.paid > 0) {
                Amount("Ya dejó", ticket.paid.quetzales())
                if (ticket.balance > 0) Amount("Le falta pagar", ticket.balance.quetzales(), strong = true, color = Tone.Ambar)
            }
        }
        BigButton("Avisarle por WhatsApp", {
            context.whatsapp(ticket.phone, readyMessage(ticket))
            prefs.markNotified(ticket.id)
            close()
        }, color = Tone.Verde, icon = R.drawable.f_chat)
        QuietButton("Después", ::close, Modifier.fillMaxWidth())
        BackLink("Me equivoqué, todavía no está lista", {
            close()
            notices.attempt {
                core.tickets.move(ticket, Stage.WASHING)
                notices.say("Boleta ${ticket.folio}: sigue lavándose.")
            }
        }, color = Tone.Gris)
    }
}
