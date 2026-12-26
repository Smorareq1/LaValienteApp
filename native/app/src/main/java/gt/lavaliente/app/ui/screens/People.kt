package gt.lavaliente.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import gt.lavaliente.app.R
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.capitalized
import gt.lavaliente.app.core.daysAgo
import gt.lavaliente.app.core.digits
import gt.lavaliente.app.core.firstName
import gt.lavaliente.app.core.friendly
import gt.lavaliente.app.core.normalized
import gt.lavaliente.app.core.phoneLabel
import gt.lavaliente.app.core.plural
import gt.lavaliente.app.core.properName
import gt.lavaliente.app.core.quetzales
import gt.lavaliente.app.data.CustomerDraft
import gt.lavaliente.app.data.Customers
import gt.lavaliente.app.data.db.Stage
import gt.lavaliente.app.domain.BUSINESS
import gt.lavaliente.app.domain.debtMessage
import gt.lavaliente.app.domain.forgottenMessage
import gt.lavaliente.app.ui.LocalAccess
import gt.lavaliente.app.ui.LocalContainer
import gt.lavaliente.app.ui.LocalCore
import gt.lavaliente.app.ui.LocalNav
import gt.lavaliente.app.ui.LocalToday
import gt.lavaliente.app.ui.dial
import gt.lavaliente.app.ui.kit.Amount
import gt.lavaliente.app.ui.kit.Ask
import gt.lavaliente.app.ui.kit.BigButton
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
import gt.lavaliente.app.ui.kit.SearchBox
import gt.lavaliente.app.ui.kit.SectionTitle
import gt.lavaliente.app.ui.kit.rememberSpot
import gt.lavaliente.app.ui.kit.rememberTop
import gt.lavaliente.app.ui.live
import gt.lavaliente.app.ui.theme.Tone
import gt.lavaliente.app.ui.theme.Type

@Composable
fun CustomersScreen() {
    val core = LocalCore.current
    val nav = LocalNav.current
    val access = LocalAccess.current
    val all by core.customers.all.live(core.customers.all.value)
    val open by core.tickets.open.live(core.tickets.open.value)
    var text by rememberSaveable { mutableStateOf("") }
    val inShop = remember(open) { open.orEmpty().groupingBy { it.order.customerId }.eachCount() }
    val found = remember(all, text) { Customers.filter(all, normalized(text)) }
    Page(
        "Clientes", { nav.back() },
        bottom = if (!access.can("customers.create")) null else ({
            val typed = if (found.isEmpty() && text.any(Char::isLetter)) properName(text) else ""
            BigButton(if (typed.isEmpty()) "Registrar cliente" else "Registrar a $typed", { nav.open(CustomerEditRoute(name = typed)) }, icon = R.drawable.ic_person_add, height = 58.dp)
        }),
    ) {
        SearchBox(text, { text = it }, "Nombre o teléfono", Modifier.padding(horizontal = Gutter))
        if (found.isEmpty()) {
            Empty(
                R.drawable.f_clientes, if (text.isBlank()) "Todavía no hay clientes" else "Nadie con «$text»",
                if (text.isBlank()) "Se registran solos cuando recibís ropa." else "Probá con el apellido o con el teléfono.",
            )
        } else {
            LazyColumn(Modifier.weight(1f), rememberTop(text), PaddingValues(horizontal = Gutter, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(found, key = { it.id }) { PersonRow(it, inShop[it.id] ?: 0) { nav.open(CustomerRoute(it.id)) } }
            }
        }
    }
}

@Composable
fun CustomerScreen(id: String) {
    val core = LocalCore.current
    val nav = LocalNav.current
    val access = LocalAccess.current
    val context = LocalContext.current
    val notices = LocalNotices.current
    val customer = remember(id) { core.customers.one(id) }.live(null).value
    val stats = remember(id) { core.customers.stats(id) }.live(null).value
    val tickets = remember(id) { core.tickets.ofCustomer(id) }.live(null).value
    var archiving by rememberSaveable { mutableStateOf(false) }
    val today = LocalToday.current
    if (customer == null) {
        Page("Cliente", { nav.back() }) { Loading() }
        return
    }
    val owing = tickets.orEmpty().filter { it.stage == Stage.DELIVERED && it.balance > 0 }
    Page(
        customer.fullName, { nav.back() },
        trailing = {
            customer.phone?.let { phone -> IconAction(R.drawable.f_llamar, "Llamar") { context.dial(phone) } }
            if (access.can("customers.update")) IconAction(R.drawable.f_lapiz, "Corregir sus datos") { nav.open(CustomerEditRoute(id)) }
        },
        bottom = if (!access.can("orders.create") || !customer.isActive) null else ({
            BigButton("Recibir ropa de ${firstName(customer.fullName)}", { nav.open(ReceiveRoute(customerId = id)) }, icon = R.drawable.ic_shopping_basket)
        }),
    ) {
        LazyColumn(Modifier.weight(1f), rememberSpot(tickets != null), PaddingValues(start = Gutter, end = Gutter, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Panel(padding = PaddingValues(16.dp)) {
                    Amount("Teléfono", customer.phone?.let(::phoneLabel) ?: "Sin teléfono")
                    customer.nit?.let { Amount("NIT", it) }
                    customer.address?.takeIf(String::isNotBlank)?.let { Amount("Dirección", it) }
                    if (stats != null && stats.tickets > 0) {
                        Amount("Ha traído ropa", plural(stats.tickets, "vez", "veces"))
                        Amount("Ha gastado", stats.amount.quetzales())
                        stats.lastDay?.let { Amount("Última visita", Days.parse(it).friendly(today).capitalized()) }
                    }
                    customer.notes?.takeIf(String::isNotBlank)?.let {
                        Rule(Modifier.padding(vertical = 8.dp))
                        Text(it, style = Type.Body)
                    }
                }
            }
            if (!customer.isActive) item { Note("Está archivado: no aparece al recibir ropa.") }
            if (owing.isNotEmpty()) {
                item {
                    Note("Debe ${owing.sumOf { it.balance }.quetzales()} de ropa que ya se llevó.") {
                        WhatsAppButton("Recordarle", customer.phone, { debtMessage(owing) })
                    }
                }
            }
            if (customer.phone != null) {
                item {
                    WhatsAppButton("Escribirle por WhatsApp", customer.phone, { "Hola ${firstName(customer.fullName)}, le saluda $BUSINESS. " }, Modifier.fillMaxWidth())
                }
            }
            item { SectionTitle("Sus boletas") }
            when {
                tickets == null -> item { Loading() }
                tickets.isEmpty() -> item { Text("Todavía no ha traído ropa.", style = Type.Body, color = Tone.Gris) }
                else -> items(tickets, key = { it.id }) { ticket ->
                    TicketRow(
                        ticket, today, { nav.open(TicketRoute(ticket.id)) }, title = ticket.stage.label,
                        detail = listOfNotNull(ticket.day.friendly(today), plural(ticket.pieces, "prenda").takeIf { ticket.pieces > 0 }, ticket.order.total.quetzales()).joinToString(", ").capitalized(),
                    )
                }
            }
            if (access.can("customers.archive") && customer.isActive) {
                item { BackLink("Archivar a este cliente", { archiving = true }, Tone.Rojo) }
            }
        }
    }
    if (archiving) {
        Ask("¿Archivar a ${customer.fullName}?", "Deja de aparecer en las búsquedas. Sus boletas se quedan.", "Archivar", {
            notices.attempt {
                val done = core.customers.archive(customer)
                nav.back()
                notices.done("${customer.fullName} quedó en el archivo.", done.undo)
            }
        }, { archiving = false }, icon = R.drawable.f_cliente)
    }
}

@Composable
fun CustomerEditScreen(id: String?, typed: String = "") {
    val core = LocalCore.current
    val nav = LocalNav.current
    val notices = LocalNotices.current
    val all by core.customers.all.live(core.customers.all.value)
    val customer = all.firstOrNull { it.id == id }
    var loaded by rememberSaveable { mutableStateOf(id == null) }
    var name by rememberSaveable { mutableStateOf(typed) }
    var phone by rememberSaveable { mutableStateOf("") }
    var nit by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(customer) {
        if (loaded || customer == null) return@LaunchedEffect
        name = customer.fullName
        phone = customer.phone.orEmpty()
        nit = customer.nit.orEmpty()
        address = customer.address.orEmpty()
        notes = customer.notes.orEmpty()
        loaded = true
    }
    val phoneError = phoneProblem(phone)
    val ok = loaded && name.trim().length >= 2 && phoneError == null && nitProblem(nit) == null
    fun save() {
        if (!ok || busy) return
        busy = true
        notices.attempt({ busy = false }) {
            val draft = CustomerDraft(
                name, phone.trim().ifEmpty { null }, nit.trim().uppercase().ifEmpty { null }, address.trim().ifEmpty { null }, notes.trim().ifEmpty { null },
            )
            if (customer == null) {
                val done = core.customers.create(draft)
                nav.replace(CustomerRoute(done.value))
                notices.say("Cliente registrado.")
            } else {
                core.customers.update(customer, draft)
                nav.back()
                notices.say("Datos corregidos.")
            }
        }
    }
    Page(
        if (id == null) "Cliente nuevo" else "Corregir datos", { nav.back() },
        bottom = { BigButton("Guardar", ::save, enabled = ok, busy = busy, icon = R.drawable.ic_check) },
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Field(name, { name = it.take(120) }, "Nombre", capitalize = KeyboardCapitalization.Words, eager = true)
            Field(phone, { phone = it.filter { c -> c.isDigit() || c in "+ -" }.take(20) }, "Teléfono", placeholder = "8 números", keyboard = KeyboardType.Phone, error = phoneError.takeIf { digits(phone).length >= 4 })
            Field(nit, { nit = it.trim().take(14) }, "NIT", placeholder = "CF", capitalize = KeyboardCapitalization.Characters, error = nitProblem(nit))
            Field(address, { address = it.take(300) }, "Dirección", placeholder = "Para llevarle la ropa")
            Field(notes, { notes = it.take(500) }, "Algo que recordar", placeholder = "Alergias, cómo le gusta la ropa…", single = false, action = ImeAction.Default)
        }
    }
}

/** Ropa que ya se llevaron y no se terminó de pagar. */
@Composable
fun DebtsScreen() {
    val core = LocalCore.current
    val nav = LocalNav.current
    val owing = remember { core.tickets.owing() }.live(null).value
    val today = LocalToday.current
    Page("Quién debe", { nav.back() }) {
        when {
            owing == null -> Loading()
            owing.isEmpty() -> Empty(R.drawable.f_monedas, "Nadie debe nada", "Cuando alguien se lleve la ropa sin terminar de pagar, aparece aquí.")
            else -> LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = Gutter, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val groups = owing.groupBy { it.order.customerId }.values.sortedByDescending { list -> list.sumOf { it.balance } }
                item {
                    Panel(padding = PaddingValues(16.dp)) {
                        Text("En total te deben", style = Type.Strong, color = Tone.Gris)
                        Text(owing.sumOf { it.balance }.quetzales(), style = Type.Huge, color = Tone.Ambar)
                        Text(plural(groups.size, "persona"), style = Type.Small, color = Tone.Gris)
                    }
                }
                items(groups, key = { it.first().order.customerId }) { tickets ->
                    val one = tickets.first()
                    Panel {
                        LinkRow(
                            R.drawable.f_cliente, one.name,
                            { nav.open(if (tickets.size == 1) TicketRoute(one.id) else CustomerRoute(one.order.customerId)) },
                            tickets.joinToString(", ") { "Boleta ${it.folio}" } + ", " + (one.order.deliveredAt?.let { Days.of(it).friendly(today) } ?: ""),
                            value = tickets.sumOf { it.balance }.quetzales(), valueColor = Tone.Ambar,
                        )
                        Row(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            WhatsAppButton("Recordarle", one.phone, { debtMessage(tickets) }, Modifier.weight(1f))
                            QuietButton("Ya pagó", { nav.open(if (tickets.size == 1) TicketRoute(one.id, pay = true) else CustomerRoute(one.order.customerId)) }, Modifier.weight(1f), Tone.Verde, R.drawable.f_billete)
                        }
                    }
                }
            }
        }
    }
}

/** Lo que lleva semanas en el estante y nadie viene a traer. */
@Composable
fun ForgottenScreen() {
    val core = LocalCore.current
    val nav = LocalNav.current
    val prefs = LocalContainer.current.prefs
    val open by core.tickets.open.live(core.tickets.open.value)
    val today = LocalToday.current
    val old = open?.filter { it.age(today) >= FORGOTTEN_DAYS }
    Page("Ropa olvidada", { nav.back() }) {
        when {
            old == null -> Loading()
            old.isEmpty() -> Empty(R.drawable.f_doblada, "No hay ropa olvidada", "Aquí aparece la que lleva $FORGOTTEN_DAYS días o más en la tienda.")
            else -> LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = Gutter, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { Text("${plural(old.size, "boleta")} con $FORGOTTEN_DAYS días o más aquí.", style = Type.Body, color = Tone.Gris) }
                items(old, key = { it.id }) { ticket ->
                    var told by remember(ticket.id) { mutableStateOf(prefs.notifiedAt(ticket.id)) }
                    TicketRow(ticket, today, { nav.open(TicketRoute(ticket.id)) }, detail = "${ticket.stage.label}, ${daysAgo(ticket.age(today))}") {
                        WhatsAppButton(
                            told?.let { "Avisado ${Days.of(it).friendly()}. Avisar otra vez" } ?: "Preguntarle cuándo viene",
                            ticket.phone, { forgottenMessage(ticket) }, Modifier.fillMaxWidth(),
                        ) {
                            prefs.markNotified(ticket.id)
                            told = System.currentTimeMillis()
                        }
                    }
                }
            }
        }
    }
}
