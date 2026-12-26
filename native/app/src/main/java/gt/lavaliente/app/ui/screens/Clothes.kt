package gt.lavaliente.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import gt.lavaliente.app.R
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.friendly
import gt.lavaliente.app.core.normalized
import gt.lavaliente.app.core.said
import gt.lavaliente.app.core.whatsappNumber
import gt.lavaliente.app.data.Customers
import gt.lavaliente.app.data.db.Stage
import gt.lavaliente.app.data.db.Ticket
import gt.lavaliente.app.domain.URGENT
import gt.lavaliente.app.domain.readyMessage
import gt.lavaliente.app.ui.LocalAccess
import gt.lavaliente.app.ui.LocalContainer
import gt.lavaliente.app.ui.LocalCore
import gt.lavaliente.app.ui.LocalNav
import gt.lavaliente.app.ui.LocalToday
import gt.lavaliente.app.ui.kit.Choice
import gt.lavaliente.app.ui.kit.Empty
import gt.lavaliente.app.ui.kit.Glyph
import gt.lavaliente.app.ui.kit.Gutter
import gt.lavaliente.app.ui.kit.LinkRow
import gt.lavaliente.app.ui.kit.Loading
import gt.lavaliente.app.ui.kit.LocalNotices
import gt.lavaliente.app.ui.kit.Page
import gt.lavaliente.app.ui.kit.Panel
import gt.lavaliente.app.ui.kit.QuietButton
import gt.lavaliente.app.ui.kit.SearchBox
import gt.lavaliente.app.ui.kit.SectionTitle
import gt.lavaliente.app.ui.kit.Tile
import gt.lavaliente.app.ui.kit.Washer
import gt.lavaliente.app.ui.kit.color
import gt.lavaliente.app.ui.kit.rememberTop
import gt.lavaliente.app.ui.live
import gt.lavaliente.app.ui.theme.Tone
import gt.lavaliente.app.ui.theme.Type
import kotlinx.coroutines.delay

/** Dónde está cada bolsa y qué le toca. Un solo botón por boleta: el siguiente paso. */
@Composable
fun ClothesTab(stage: Stage, onStage: (Stage) -> Unit) {
    val core = LocalCore.current
    val nav = LocalNav.current
    val open by core.tickets.open.live(core.tickets.open.value)
    val today = LocalToday.current
    val urgent = core.catalog.data.value.services.firstOrNull { it.code == URGENT }?.id
    val counts = open.orEmpty().groupingBy { it.stage }.eachCount()
    var text by rememberSaveable { mutableStateOf("") }
    var pending by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = Gutter, end = Gutter, top = 10.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            val past = stage == Stage.DELIVERED
            Text(if (past) "Ya entregadas" else "Ropa", Modifier.weight(1f), style = Type.Title)
            QuietButton(
                if (past) "Volver" else "Ya entregadas", { onStage(if (past) Stage.RECEIVED else Stage.DELIVERED) },
                icon = if (past) R.drawable.ic_chevron_left else R.drawable.ic_history, color = Tone.Gris,
            )
        }
        if (stage != Stage.DELIVERED) {
            SearchBox(text, { text = it }, "Nombre o número de boleta", Modifier.padding(horizontal = Gutter))
        }
        if (stage != Stage.DELIVERED && text.isNotBlank()) {
            // Se busca en toda la ropa de la tienda: quien busca un nombre no sabe en qué va.
            // Primero la de esta lista, y de esa la que falta por decir qué se le hace.
            val found = open?.let { match(it, text) }?.sortedWith(
                exactFirst(text).thenBy { it.stage != stage }.thenBy { !it.needsServices }.then(workOrder(urgent)),
            )
            val keyboard = with(LocalDensity.current) { WindowInsets.ime.getBottom(this).toDp() }
            TicketList(
                found, PaddingValues(start = Gutter, end = Gutter, top = 14.dp, bottom = maxOf(14.dp, keyboard)), spot = rememberTop(text),
                empty = {
                    Empty(R.drawable.f_lupa, "Nada en la tienda con «${text.trim()}»", "Probá con el apellido, el teléfono o el número. O puede que ya se la hayan llevado.") {
                        QuietButton("Buscar en las entregadas", { nav.open(FindRoute(text.trim())) }, icon = R.drawable.ic_search)
                    }
                },
            ) { ticket ->
                TicketRow(ticket, today, { nav.open(TicketRoute(ticket.id)) }, detail = "${ticket.stage.label}, ${whenReceived(ticket, today)}", footer = { NextStep(ticket) })
            }
            return@Column
        }
        if (stage != Stage.DELIVERED) {
            Row(Modifier.fillMaxWidth().padding(horizontal = Gutter).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Stage.RECEIVED, Stage.WASHING, Stage.READY).forEach { option ->
                    StageTab(option, counts[option] ?: 0, stage == option, Modifier.weight(1f)) { onStage(option) }
                }
            }
        }
        if (stage == Stage.DELIVERED) {
            val delivered by remember { core.tickets.delivered() }.live(null)
            TicketList(
                delivered, PaddingValues(Gutter),
                empty = { Empty(R.drawable.f_bolsa, "Todavía no se ha entregado nada", "Aquí queda la ropa que ya se llevaron.") },
            ) { ticket ->
                TicketRow(
                    ticket, today, { nav.open(TicketRoute(ticket.id)) },
                    detail = ticket.order.deliveredAt?.let { "Se entregó ${Days.of(it).friendly(today)}, ${Days.timeOf(it).friendly()}" },
                )
            }
        } else {
            val here = open?.filter { it.stage == stage }?.sortedWith(workOrder(urgent))
            val bare = here.orEmpty().count { it.needsServices }
            // Para ponerles servicios a todas de una vez, sin ir saltando las que ya tienen.
            val only = pending && bare > 0
            if (bare in 1 until here.orEmpty().size) {
                Choice(
                    if (only) "Ver todas" else "Ver solo las que no tienen servicios: $bare", only, { pending = !pending },
                    Modifier.fillMaxWidth().padding(horizontal = Gutter).padding(top = 10.dp), minHeight = 50.dp,
                )
            }
            // Cada momento tiene su propia lista: al cambiar, se empieza desde arriba.
            key(stage, only) { TicketList(
                if (only) here?.filter { it.needsServices } else here, PaddingValues(Gutter),
                empty = {
                    when (stage) {
                        Stage.RECEIVED -> Empty(R.drawable.f_canasta, "No hay ropa por lavar", "Todo lo que se recibió ya está en camino.")
                        Stage.WASHING -> Empty(R.drawable.f_lavadora, "No hay nada lavándose", "Cuando empecés a lavar una boleta va a aparecer aquí.")
                        else -> Empty(R.drawable.f_doblada, "No hay ropa lista", "Lo que termines de lavar espera aquí a que lo recojan.")
                    }
                },
            ) { ticket ->
                TicketRow(ticket, today, { nav.open(TicketRoute(ticket.id)) }, footer = { NextStep(ticket) })
            } }
        }
    }
}

/** Cuántas boletas hay en cada momento, y cuál se está viendo. */
@Composable
private fun StageTab(stage: Stage, count: Int, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Tile(onClick, modifier, Tone.Blanco, border = if (selected) BorderStroke(2.dp, Tone.Magenta) else null, role = Role.Tab, selected = selected) {
        Column(Modifier.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (stage) {
                    // El agua se mueve cuando de verdad hay algo lavándose.
                    Stage.WASHING -> Washer(size = 34.dp, spinning = count > 0, forSeconds = 20f)
                    Stage.READY -> Glyph(R.drawable.f_doblada, Tone.Tinta, 34.dp)
                    else -> Glyph(R.drawable.f_canasta, Tone.Tinta, 34.dp)
                }
                Text("$count", Modifier.padding(start = 8.dp), style = Type.Big, color = if (selected) Tone.Magenta else Tone.Tinta)
            }
            Text(stage.plural, Modifier.padding(top = 4.dp), style = Type.Small, color = if (selected) Tone.Magenta else Tone.Gris)
        }
    }
}

@Composable
private fun TicketList(
    tickets: List<Ticket>?,
    padding: PaddingValues,
    empty: @Composable () -> Unit,
    spot: LazyListState = rememberLazyListState(),
    row: @Composable (Ticket) -> Unit,
) {
    if (tickets == null) return Loading()
    if (tickets.isEmpty()) return empty()
    LazyColumn(Modifier.fillMaxSize(), spot, padding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(tickets, key = { it.id }) { Column(Modifier.animateItem()) { row(it) } }
    }
}

/** El paso que sigue, y avisar cuando ya está lista. */
@Composable
fun NextStep(ticket: Ticket) {
    val core = LocalCore.current
    val nav = LocalNav.current
    val access = LocalAccess.current
    val notices = LocalNotices.current
    val finished = LocalFinished.current
    val prefs = LocalContainer.current.prefs
    fun move(to: Stage, said: String) = notices.attempt {
        val done = core.tickets.move(ticket, to)
        notices.done("Boleta ${ticket.folio}: $said", done.undo)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (ticket.stage) {
            Stage.RECEIVED -> if (access.can("orders.update")) {
                if (ticket.needsServices) QuietButton("Poner servicios", { nav.open(AssignRoute(ticket.id)) }, Modifier.fillMaxWidth(), Tone.Magenta, R.drawable.f_mano)
                else QuietButton("Empezar a lavar", { move(Stage.WASHING, "lavando") }, Modifier.fillMaxWidth(), Tone.Magenta, R.drawable.f_lavadora)
            }
            Stage.WASHING -> if (access.can("orders.update")) {
                QuietButton("Ya está lista", {
                    if (ticket.needsServices) nav.open(AssignRoute(ticket.id, finish = true)) else notices.attempt { finish(core, notices, finished, ticket) }
                }, Modifier.fillMaxWidth(), Tone.Magenta, R.drawable.f_doblada)
            }
            Stage.READY -> {
                if (whatsappNumber(ticket.phone) != null) {
                    var told by remember(ticket.id) { mutableStateOf(prefs.notifiedAt(ticket.id)) }
                    WhatsAppButton(
                        told?.let { "Avisado ${Days.of(it).friendly()}. Avisar otra vez" } ?: "Avisar por WhatsApp",
                        ticket.phone, { readyMessage(ticket) }, Modifier.fillMaxWidth(),
                    ) {
                        prefs.markNotified(ticket.id)
                        told = System.currentTimeMillis()
                    }
                }
                if (access.can("orders.deliver")) {
                    QuietButton("Entregar", { nav.open(HandRoute(ticket.id)) }, Modifier.fillMaxWidth(), Tone.Magenta, R.drawable.f_bolsa)
                }
            }
            else -> Unit
        }
    }
}

/** ¿Qué ropa se lleva? Lista primero la que está lista. */
@Composable
fun DeliverScreen() {
    val core = LocalCore.current
    val nav = LocalNav.current
    val open by core.tickets.open.live(core.tickets.open.value)
    var text by rememberSaveable { mutableStateOf("") }
    val today = LocalToday.current
    val found = open?.let { all -> match(all, text) }
        ?.sortedWith(exactFirst(text).thenBy { it.stage != Stage.READY }.thenBy { it.order.orderDate })

    Page("¿Qué ropa se lleva?", { nav.back() }) {
        SearchBox(text, { text = it }, "Nombre o número de boleta", Modifier.padding(horizontal = Gutter))
        TicketList(
            found, PaddingValues(horizontal = Gutter, vertical = 14.dp), spot = rememberTop(text),
            empty = {
                if (text.isBlank()) {
                    Empty(R.drawable.f_doblada, "No hay ropa en la tienda", "Todo lo que se recibió ya se entregó.")
                } else {
                    Empty(
                        R.drawable.f_lupa, "Nada en la tienda con «${text.trim()}»", "Probá con el apellido, el teléfono o el número de la boleta. O puede que ya se la hayan llevado.",
                    ) { QuietButton("Buscar en las entregadas", { nav.open(FindRoute(text.trim())) }, icon = R.drawable.ic_search) }
                }
            },
        ) { ticket -> TicketRow(ticket, today, { nav.open(HandRoute(ticket.id)) }, detail = "${ticket.stage.label}, ${whenReceived(ticket, today)}") }
    }
}

private fun match(all: List<Ticket>, text: String): List<Ticket> {
    val words = normalized(text).split(' ').filter(String::isNotEmpty)
    if (words.isEmpty()) return all
    return all.filter { ticket ->
        val hay = (ticket.customer?.searchKey ?: "") + " " + ticket.folio.lowercase()
        words.all { it in hay }
    }
}

/** El número completo va primero: quien escribe 104 busca la 104, no la 10433. */
private fun exactFirst(text: String): Comparator<Ticket> = compareByDescending { it.folio == text.trim() }

/** Buscar cualquier cosa: ropa de hoy, de hace meses, o un cliente. */
@Composable
fun FindScreen(typed: String = "") {
    val core = LocalCore.current
    val nav = LocalNav.current
    val focus = remember { FocusRequester() }
    var text by rememberSaveable { mutableStateOf(typed) }
    var found by remember { mutableStateOf<List<Ticket>?>(null) }
    val customers by core.customers.all.live(core.customers.all.value)
    val key = normalized(text)
    val today = LocalToday.current

    LaunchedEffect(Unit) { if (typed.isEmpty()) focus.requestFocus() }
    LaunchedEffect(key) {
        if (key.length < 2 && key.toIntOrNull() == null) {
            found = null
        } else {
            delay(120)
            found = core.tickets.search(key).sortedWith(exactFirst(text).thenBy { !it.stage.isOpen })
        }
    }

    Page("Buscar", { nav.back() }) {
        SearchBox(text, { text = it }, "Nombre, teléfono o boleta", Modifier.padding(horizontal = Gutter), focus)
        val people = if (key.length < 2) emptyList() else Customers.filter(customers, key).take(4)
        val tickets = found
        when {
            tickets == null -> Empty(R.drawable.f_lupa, "¿A quién buscás?", "Escribí parte del nombre, el teléfono o el número de la boleta.")
            tickets.isEmpty() && people.isEmpty() -> Empty(R.drawable.f_lupa, "Nada con «$text»", "Revisá que esté bien escrito o probá con el teléfono.")
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = Gutter, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (people.isNotEmpty()) {
                    item {
                        Panel {
                            people.forEach { LinkRow(R.drawable.f_cliente, it.fullName, { nav.open(CustomerRoute(it.id)) }, it.phone) }
                        }
                    }
                }
                if (tickets.isNotEmpty()) item { SectionTitle("Boletas") }
                items(tickets, key = { it.id }) { ticket ->
                    TicketRow(
                        ticket, today, { nav.open(TicketRoute(ticket.id)) },
                        detail = ticket.order.deliveredAt?.let { "Se entregó ${Days.of(it).said(today)}" } ?: "${ticket.stage.label}, recibida ${ticket.day.said(today)}",
                    )
                }
            }
        }
    }
}
