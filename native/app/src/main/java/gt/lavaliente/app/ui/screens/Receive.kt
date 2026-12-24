package gt.lavaliente.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import gt.lavaliente.app.R
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.ONE
import gt.lavaliente.app.core.digits
import gt.lavaliente.app.core.firstName
import gt.lavaliente.app.core.normalized
import gt.lavaliente.app.core.phoneLabel
import gt.lavaliente.app.core.plural
import gt.lavaliente.app.core.properName
import gt.lavaliente.app.core.quantity
import gt.lavaliente.app.core.quetzales
import gt.lavaliente.app.data.CatalogData
import gt.lavaliente.app.data.Customers
import gt.lavaliente.app.data.db.Customer
import gt.lavaliente.app.data.db.GarmentType
import gt.lavaliente.app.data.db.Method
import gt.lavaliente.app.data.db.ServiceOption
import gt.lavaliente.app.data.db.ServiceType
import gt.lavaliente.app.data.db.chargeLabel
import gt.lavaliente.app.domain.HAND_WASH
import gt.lavaliente.app.domain.PriceBook
import gt.lavaliente.app.domain.PricedTicket
import gt.lavaliente.app.domain.URGENT
import gt.lavaliente.app.domain.WASH_BY_WEIGHT
import gt.lavaliente.app.domain.WASH_TUB
import gt.lavaliente.app.domain.estimate
import gt.lavaliente.app.domain.handWashLevel
import gt.lavaliente.app.domain.isTiered
import gt.lavaliente.app.domain.isVariable
import gt.lavaliente.app.domain.receiptMessage
import gt.lavaliente.app.ui.LocalAccess
import gt.lavaliente.app.ui.LocalContainer
import gt.lavaliente.app.ui.LocalCore
import gt.lavaliente.app.ui.LocalNav
import gt.lavaliente.app.ui.icons.GarmentIcon
import gt.lavaliente.app.ui.icons.serviceIcon
import gt.lavaliente.app.ui.kit.Amount
import gt.lavaliente.app.ui.kit.BigButton
import gt.lavaliente.app.ui.kit.BottomBar
import gt.lavaliente.app.ui.kit.Bubbles
import gt.lavaliente.app.ui.kit.Choice
import gt.lavaliente.app.ui.kit.Fact
import gt.lavaliente.app.ui.kit.Field
import gt.lavaliente.app.ui.kit.Glyph
import gt.lavaliente.app.ui.kit.Gutter
import gt.lavaliente.app.ui.kit.IconAction
import gt.lavaliente.app.ui.kit.IconChip
import gt.lavaliente.app.ui.kit.Loading
import gt.lavaliente.app.ui.kit.LocalNotices
import gt.lavaliente.app.ui.kit.Note
import gt.lavaliente.app.ui.kit.Pad
import gt.lavaliente.app.ui.kit.PadText
import gt.lavaliente.app.ui.kit.Page
import gt.lavaliente.app.ui.kit.Panel
import gt.lavaliente.app.ui.kit.Pill
import gt.lavaliente.app.ui.kit.QuietButton
import gt.lavaliente.app.ui.kit.Rule
import gt.lavaliente.app.ui.kit.SearchBox
import gt.lavaliente.app.ui.kit.SectionTitle
import gt.lavaliente.app.ui.kit.Sheet
import gt.lavaliente.app.ui.kit.Softer
import gt.lavaliente.app.ui.kit.Stepper
import gt.lavaliente.app.ui.kit.Tag
import gt.lavaliente.app.ui.kit.Tile
import gt.lavaliente.app.ui.live
import gt.lavaliente.app.ui.theme.Tone
import gt.lavaliente.app.ui.theme.Type
import java.time.LocalDate

private val STEPS = listOf("Cliente", "Ropa", "Servicio", "Pago")

/**
 * Recibir ropa: quién, qué trae, qué se le hace, cómo paga.
 *
 * Una pregunta por pantalla, el total siempre a la vista, y se puede saltar a
 * cualquier paso tocándolo. Corregir una boleta usa las mismas cuatro pantallas.
 */
@Composable
fun ReceiveScreen(ticketId: String?, customerId: String?) {
    val core = LocalCore.current
    val nav = LocalNav.current
    val prefs = LocalContainer.current.prefs
    val notices = LocalNotices.current
    val focus = LocalFocusManager.current
    val model = viewModel { ReceiveModel(core, prefs, ticketId, customerId) }
    val draft = model.draft
    val catalog by core.catalog.data.live(core.catalog.data.value)
    val book = remember(catalog, draft.day) { catalog.book(draft.day) }
    val priced = remember(draft, book) { model.priced(book) }
    val customers by core.customers.all.live(core.customers.all.value)
    val customer = customers.firstOrNull { it.id == draft.customerId }
    val name = draft.newName ?: customer?.fullName

    if (model.loading) {
        Page("Corregir", { nav.back() }) { Loading() }
        return
    }
    val saved = model.saved
    if (saved != null && model.editing == null) {
        ReceivedScreen(saved)
        return
    }

    val step = draft.step
    fun back() {
        focus.clearFocus()
        if (step > 0 && model.editing == null) model.go(step - 1) else nav.back()
    }
    BackHandler { back() }

    var serialError by remember { mutableStateOf<String?>(null) }
    // También cuando llega una boleta de otro teléfono: pudo usar el mismo número.
    val open by core.tickets.open.live(null)
    LaunchedEffect(draft.serial, open) {
        val serial = draft.serial.trim()
        serialError = if (serial.isEmpty()) null else core.tickets.serialProblem(serial, draft.ticketId)
        if (serialError != null) model.refreshSerial()
    }

    fun save() {
        focus.clearFocus()
        notices.attempt {
            model.save(book, customer?.nit)
            model.editing?.let {
                nav.back()
                notices.say("Boleta ${draft.serial.ifBlank { it.folio }} corregida.")
            }
        }
    }

    // Un botón apagado sin explicación deja a cualquiera atorado: siempre se dice qué falta.
    val problem = priced.blockers.firstOrNull() ?: serialError ?: nitProblem(draft.nit)
    val ready = draft.hasCustomer && priced.canSave && problem == null && (draft.pays != Pays.PART || draft.advance > 0)

    Page(
        model.editing?.let { "Corregir la boleta ${it.folio}" } ?: when (step) {
            0 -> "¿De quién es la ropa?"
            1 -> "¿Qué ropa trae?"
            2 -> "¿Qué le hacemos?"
            else -> "¿Cómo paga?"
        },
        ::back,
        trailing = {
            if (model.editing == null && step > 0) IconAction(R.drawable.ic_close, "Salir", Tone.Gris) { nav.back() }
        },
        bottom = when {
            model.editing != null -> ({
                if (problem != null) {
                    val where = if (priced.blockers.isNotEmpty()) 2 else 3
                    Note(problem, action = if (step == where) null else ({ QuietButton("Arreglar", { model.go(where) }) }))
                }
                BigButton("Guardar cambios, total ${priced.total.quetzales()}", ::save, enabled = ready, busy = model.saving)
            })
            step == 0 -> null
            step == 1 -> ({
                BigButton(if (draft.pieces == 0) "Seguir sin contar" else "Seguir con ${plural(draft.pieces, "prenda")}", { model.go(2) })
            })
            step == 2 -> ({
                if (priced.blockers.isNotEmpty()) Note(priced.blockers.first())
                BigButton(
                    if (priced.charges.isEmpty()) "Elegí qué se le hace" else "Seguir, van ${priced.total.quetzales()}",
                    { model.go(3) }, enabled = priced.canSave,
                )
            })
            else -> ({
                if (problem != null) Note(problem)
                val money = model.advance(priced.total)
                val change = model.given?.takeIf { draft.pays == Pays.ALL && draft.method == Method.CASH }?.minus(priced.total)?.takeIf { it > 0 }
                BigButton(
                    (if (money == null) "Guardar boleta" else "Cobrar ${money.amount.quetzales()} y guardar") +
                        if (change != null) "\nVuelto: ${change.quetzales()}" else "",
                    ::save, enabled = ready, busy = model.saving, icon = R.drawable.ic_check,
                )
            })
        },
    ) {
        StepBar(step, { it == 0 || draft.hasCustomer }, done = { index ->
            when (index) {
                0 -> draft.hasCustomer
                1 -> draft.pieces > 0
                2 -> priced.canSave
                else -> false
            }
        }) {
            focus.clearFocus()
            model.go(it)
        }
        if (step > 0 && name != null) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Gutter).padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Initial(name, 32.dp)
                Spacer(Modifier.width(8.dp))
                Text(name, Modifier.weight(1f), style = Type.Strong, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (priced.total > 0 && step != 3) Text(priced.total.quetzales(), style = Type.Head, color = Tone.Magenta)
            }
        }
        AnimatedContent(
            step, Modifier.weight(1f).fillMaxWidth(), label = "paso",
            transitionSpec = {
                val sign = if (targetState > initialState) 1 else -1
                (slideInHorizontally(tween(200)) { sign * it / 6 } + fadeIn(tween(150))) togetherWith
                    (slideOutHorizontally(tween(160)) { -sign * it / 8 } + fadeOut(tween(100)))
            },
        ) { shown ->
            Column(Modifier.fillMaxSize()) {
                when (shown) {
                    0 -> CustomerStep(model, customers, name)
                    1 -> GarmentStep(model, catalog)
                    2 -> ServiceStep(model, catalog, book, priced)
                    else -> PayStep(model, book, priced, customer, serialError)
                }
            }
        }
    }
}

/** Dónde voy y qué falta. Tocar un paso lleva a él. */
@Composable
private fun StepBar(step: Int, can: (Int) -> Boolean, done: (Int) -> Boolean, onStep: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Gutter).padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        STEPS.forEachIndexed { index, label ->
            val here = index == step
            val ok = done(index) && !here
            Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).selectable(here, enabled = can(index), role = Role.Tab) { onStep(index) }.padding(vertical = 8.dp)) {
                val filled by animateFloatAsState(if (here || ok) 1f else 0f, tween(320), label = "avance")
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Tone.Linea)) {
                    Box(Modifier.fillMaxWidth(filled).height(6.dp).clip(CircleShape).background(Tone.Magenta))
                }
                Row(Modifier.padding(top = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, style = Type.Small, color = if (here) Tone.Magenta else if (ok) Tone.Tinta else Tone.Gris)
                    if (ok) Glyph(R.drawable.ic_check, Tone.Magenta, 18.dp, modifier = Modifier.padding(start = 3.dp))
                }
            }
        }
    }
}

// -- 1. Cliente ------------------------------------------------------------------

@Composable
private fun ColumnScope.CustomerStep(model: ReceiveModel, all: List<Customer>, chosen: String?) {
    val core = LocalCore.current
    val access = LocalAccess.current
    var text by rememberSaveable { mutableStateOf("") }
    var registering by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val recent by core.customers.recent.live(core.customers.recent.value)
    val open by core.tickets.open.live(core.tickets.open.value)
    val inShop = remember(open) { open.orEmpty().groupingBy { it.order.customerId }.eachCount() }
    val key = normalized(text)
    val found = remember(all, key) { if (key.isEmpty()) emptyList() else Customers.filter(all, key).take(40) }

    LaunchedEffect(chosen == null) { if (chosen == null) focus.requestFocus() }

    SearchBox(text, { text = it }, "Nombre o teléfono", Modifier.padding(horizontal = Gutter), focus)
    LazyColumn(
        Modifier.weight(1f), contentPadding = PaddingValues(horizontal = Gutter, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (chosen != null && key.isEmpty()) {
            item {
                if (model.restored) {
                    val pieces = model.draft.pieces
                    Note("Quedó a medias la boleta de $chosen" + (if (pieces > 0) ", con ${plural(pieces, "prenda")}." else "."), icon = R.drawable.f_reloj, color = Tone.Cielo, soft = Tone.CieloSoft)
                    Spacer(Modifier.height(10.dp))
                }
                BigButton("Seguir con ${firstName(chosen)}", { model.resume() })
                if (model.restored) {
                    Spacer(Modifier.height(10.dp))
                    QuietButton("Empezar una boleta nueva", { model.startOver() }, Modifier.fillMaxWidth())
                }
            }
        }
        if (key.isNotEmpty() && access.can("customers.create")) {
            item(key = "nuevo") {
                val number = digits(text).length >= 4 && text.none(Char::isLetter)
                NewPerson(if (number) "Registrar el número ${text.trim()}" else "Registrar a ${properName(text)}") { registering = true }
            }
        }
        if (key.isEmpty()) {
            if (recent.isNotEmpty()) item { SectionTitle("Los últimos que vinieron") }
            items(recent, key = { it.id }) { PersonRow(it, inShop[it.id] ?: 0) { model.choose(it) } }
        } else {
            items(found, key = { it.id }) { PersonRow(it, inShop[it.id] ?: 0) { model.choose(it) } }
        }
    }
    if (registering) {
        RegisterSheet(text, all, { registering = false }, { registering = false; model.choose(it) }) { name, phone ->
            registering = false
            model.register(name, phone)
        }
    }
}

@Composable
private fun NewPerson(text: String, onClick: () -> Unit) = Tile(onClick, fill = Tone.MagentaSoft, shape = Softer) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconChip(R.drawable.f_persona_mas, Tone.Blanco)
        Spacer(Modifier.width(14.dp))
        Text(text, Modifier.weight(1f), style = Type.Strong, color = Tone.Magenta)
    }
}

/** Alguien de la lista, con su inicial para encontrarlo de un vistazo. */
@Composable
fun PersonRow(customer: Customer, inShop: Int = 0, detail: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(Softer).background(Tone.Blanco).clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 70.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Initial(customer.fullName)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(customer.fullName, style = Type.Strong, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail ?: customer.phone?.let(::phoneLabel) ?: "Sin teléfono", style = Type.Small, color = Tone.Gris)
        }
        if (inShop > 0) {
            Column(Modifier.padding(start = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Pill(if (inShop == 1) "Tiene ropa" else "$inShop boletas", Tone.Gris, Tone.Fondo)
            }
        }
    }
}

/** La inicial, para encontrar a alguien de un vistazo en la lista. */
@Composable
fun Initial(name: String, size: Dp = 46.dp) = Box(Modifier.size(size).clip(CircleShape).background(Tone.MagentaSoft), Alignment.Center) {
    Text(name.take(1).uppercase(), style = Type.Head.copy(fontSize = Type.Head.fontSize * (size / 46.dp)), color = Tone.Magenta)
}

/** El teléfono como lo acepta el sistema, o qué tiene de malo. */
fun phoneProblem(text: String): String? {
    val d = digits(text)
    return if (text.isBlank() || d.length in 8..15) null else "Un teléfono lleva 8 números. Van ${d.length}."
}

@Composable
private fun RegisterSheet(typed: String, all: List<Customer>, onClose: () -> Unit, onExisting: (Customer) -> Unit, onDone: (String, String?) -> Unit) {
    val isNumber = typed.none(Char::isLetter) && digits(typed).isNotEmpty()
    var name by rememberSaveable { mutableStateOf(if (isNumber) "" else properName(typed)) }
    var phone by rememberSaveable { mutableStateOf(if (isNumber) digits(typed) else "") }
    val first = remember { FocusRequester() }
    val second = remember { FocusRequester() }
    val number = digits(phone)
    val same = if (number.length < 8) null else all.firstOrNull { it.isActive && digits(it.phone).endsWith(number.takeLast(8)) }
    val problem = phoneProblem(phone)
    val ok = name.trim().length >= 2 && problem == null
    fun done() {
        if (ok) onDone(properName(name), number.ifEmpty { null })
    }
    LaunchedEffect(Unit) { runCatching { (if (isNumber) first else second).requestFocus() } }
    Sheet("Cliente nuevo", onClose) {
        Field(name, { name = it.take(120) }, "Nombre", capitalize = KeyboardCapitalization.Words, focus = first)
        Field(
            phone, { phone = it.filter { c -> c.isDigit() || c == '+' || c == ' ' }.take(18) }, "Teléfono",
            placeholder = "Para avisarle por WhatsApp", keyboard = KeyboardType.Phone, action = ImeAction.Done, onAction = ::done, focus = second,
            error = problem.takeIf { number.length > 8 },
        )
        if (same != null) {
            Note("Ese teléfono es de ${same.fullName}.") { QuietButton("Es esa persona", { onExisting(same) }) }
        }
        val say = when (number.length) {
            0 -> "Seguir sin teléfono"
            in 1..7 -> "Faltan ${plural(8 - number.length, "número")}".replace("Faltan 1 ", "Falta 1 ")
            else -> "Registrar y seguir"
        }
        BigButton(say, ::done, enabled = ok)
    }
}

// -- 2. Ropa -----------------------------------------------------------------------

@Composable
private fun ColumnScope.GarmentStep(model: ReceiveModel, catalog: CatalogData) {
    val core = LocalCore.current
    val draft = model.draft
    val active by core.catalog.garments.live(core.catalog.garments.value)
    // El orden no cambia mientras se cuenta, aunque la lista se vuelva a calcular.
    val first = remember { active }
    val shown = remember(first, active, catalog) {
        val base = first.ifEmpty { active }
        base + catalog.garments.filter { type -> type.id in draft.garments && base.none { it.id == type.id } }
    }
    var noting by rememberSaveable { mutableStateOf(false) }

    LazyVerticalGrid(
        GridCells.Fixed(3), Modifier.weight(1f),
        contentPadding = PaddingValues(start = Gutter, end = Gutter, bottom = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(shown, key = { it.id }) { type -> GarmentTile(type, draft.garments[type.id] ?: 0) { model.garment(type.id, it) } }
        item(span = { GridItemSpan(maxLineSpan) }) {
            QuietButton(
                draft.notes.ifBlank { "Anotar una mancha u otro detalle" }, { noting = true }, Modifier.fillMaxWidth().padding(top = 6.dp),
                icon = R.drawable.f_nota, color = if (draft.notes.isBlank()) Tone.Gris else Tone.Tinta,
            )
        }
    }
    if (noting) NotesSheet(draft.notes, { noting = false }) { model.change { copy(notes = it) } }
}

/** Un toque, una prenda. El menos solo aparece cuando hay algo que quitar. */
@Composable
private fun GarmentTile(type: GarmentType, count: Int, onCount: (Int) -> Unit) {
    val on = count > 0
    Box {
        Tile(
            { onCount(count + 1) }, Modifier.fillMaxWidth().height(128.dp).semantics { contentDescription = "${type.name}, $count" },
            if (on) Tone.MagentaSoft else Tone.Blanco, border = if (on) BorderStroke(2.dp, Tone.Magenta) else null, label = "Agregar",
        ) {
            Column(
                Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
            ) {
                // Con algo contado el dibujo se encoge y le deja arriba el lugar al menos y al número.
                val size by animateDpAsState(if (on) 40.dp else 56.dp, label = "prenda")
                GarmentIcon(type.name, size)
                Spacer(Modifier.height(5.dp))
                Text(
                    type.name.replace("/", " / "), Modifier.heightIn(min = 36.dp).wrapContentHeight(),
                    style = Type.Small.copy(lineHeight = Type.Small.fontSize * 1.18f),
                    textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    autoSize = if (type.name.length > 18) TextAutoSize.StepBased(11.sp, Type.Small.fontSize, 1.sp) else null,
                )
            }
        }
        if (on) {
            Text("$count", Modifier.align(Alignment.TopEnd).padding(top = 5.dp, end = 12.dp), style = Type.Big, color = Tone.Magenta)
            // Se toca toda la esquina aunque el círculo se vea chico.
            Tile({ onCount(count - 1) }, Modifier.align(Alignment.TopStart).size(50.dp).semantics { contentDescription = "Quitar ${type.name}" }, Color.Transparent, CircleShape) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(Tone.Blanco), Alignment.Center) { Glyph(R.drawable.ic_remove, Tone.Magenta, 24.dp) }
            }
        }
    }
}

private val DETAILS = listOf("Trae manchas", "Trae algo roto", "Le falta un botón", "Está desteñida", "Es delicada", "Separar blanca", "Sin suavizante", "Sin secadora")

@Composable
private fun NotesSheet(value: String, onClose: () -> Unit, onDone: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(value) }
    val parts = text.split(". ").map { it.trim().trimEnd('.') }.filter(String::isNotEmpty)
    Sheet("¿Qué hay que recordar?", onClose) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DETAILS.forEach { detail ->
                val on = detail in parts
                Choice(detail, on, { text = (if (on) parts - detail else parts + detail).joinToString(". ") }, minHeight = 52.dp)
            }
        }
        Field(text, { text = it.take(500) }, "Con tus palabras", single = false, action = ImeAction.Default)
        BigButton("Guardar", { onDone(text.trim()); onClose() })
    }
}

// -- 3. Servicio ---------------------------------------------------------------------

@Composable
private fun ColumnScope.ServiceStep(model: ReceiveModel, catalog: CatalogData, book: PriceBook, priced: PricedTicket) {
    val draft = model.draft
    var weighing by rememberSaveable { mutableStateOf(false) }
    var pricing by rememberSaveable { mutableStateOf<String?>(null) }
    // Un servicio que ya no se ofrece sigue viéndose en la boleta que lo trae.
    val services = catalog.services.filter { it.isActive || draft.charges.any { line -> line.service == it.code } }
    val main = services.filter { it.isTiered || it.code == WASH_BY_WEIGHT }
    val extras = services - main.toSet()
    val again = remember(model.last, catalog) { model.repeatable(catalog) }

    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter).padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (again.isNotEmpty() && draft.charges.isEmpty()) {
            QuietButton(
                "Igual que la última vez\n" + again.joinToString(", ") { line ->
                    val service = book.service(line.service)!!
                    (book.option(service, line.option)?.name ?: service.name).substringBefore(" (").lowercase()
                },
                { model.repeat(again) }, Modifier.fillMaxWidth(), Tone.Magenta, R.drawable.f_reloj,
            )
        }
        main.forEach { service ->
            if (service.code == WASH_BY_WEIGHT) {
                val weight = model.quantityOf(service, null)
                ServicePanel(service, weight > 0) {
                    QuietButton(
                        if (weight > 0) "${weight.quantity()} libras, ${priced.charges.firstOrNull { it.service.id == service.id }?.amount?.quetzales() ?: ""}" else "Escribir el peso",
                        { weighing = true }, Modifier.fillMaxWidth(), if (weight > 0) Tone.Magenta else Tone.Tinta,
                    )
                }
            } else {
                val options = catalog.options.filter { it.serviceTypeId == service.id && (it.isActive || model.quantityOf(service, it) > 0) }
                ServicePanel(service, options.any { model.quantityOf(service, it) > 0 }) {
                    TierOptions(model, service, options, book)
                    if (service.code == HAND_WASH) priced.warnings.forEach { Note(it) }
                }
            }
        }
        if (extras.isNotEmpty()) {
            SectionTitle("Además")
            Panel {
                extras.forEachIndexed { index, service ->
                    if (index > 0) Rule()
                    ExtraRow(model, service, book) { pricing = service.code }
                }
            }
        }
    }

    if (weighing) {
        val service = services.first { it.code == WASH_BY_WEIGHT }
        WeightSheet(model.quantityOf(service, null), book.price(service, null), { weighing = false }) { model.charge(service, null, it) }
    }
    pricing?.let { code ->
        val service = services.first { it.code == code }
        val now = draft.charges.firstOrNull { it.service == code }?.amount ?: 0
        MoneySheet("¿Cuánto por ${service.name.lowercase()}?", { pricing = null }, "Agregar", initial = now) { model.chargeAmount(service, it) }
    }
}

@Composable
private fun ServicePanel(service: ServiceType, on: Boolean, content: @Composable ColumnScope.() -> Unit) {
    Panel(padding = PaddingValues(14.dp), border = if (on) BorderStroke(2.dp, Tone.Magenta) else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconChip(serviceIcon(service.code), size = 46.dp)
            Spacer(Modifier.width(10.dp))
            Text(service.name, style = Type.Head)
        }
        Spacer(Modifier.height(10.dp))
        content()
    }
}

/** `Tina grande`, `40 min`, `5 a 9 piezas`: solo lo que distingue a una opción de otra. */
private fun optionLabel(service: ServiceType, option: ServiceOption): String {
    val inside = option.name.substringAfter('(', "").substringBefore(')')
    if (inside.isNotEmpty()) return inside
    return option.name.removePrefix(service.name).trim().ifEmpty { option.name }
}

@Composable
private fun TierOptions(model: ReceiveModel, service: ServiceType, options: List<ServiceOption>, book: PriceBook) {
    val pieces = model.draft.pieces
    val byHand = service.code == HAND_WASH
    val allByHand = model.draft.charges.none { it.service == WASH_BY_WEIGHT || it.service == WASH_TUB }
    val suggested = if (byHand && allByHand && pieces > 0) handWashLevel(options, pieces) else null
    val columns = if (options.size == 3 || options.size > 4) 3 else 2
    options.chunked(columns).forEach { row ->
        Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { option ->
                val count = model.quantityOf(service, option)
                Choice(
                    optionLabel(service, option), count > 0,
                    { model.charge(service, option, if (count > 0) 0 else ONE) }, Modifier.weight(1f),
                    detail = book.price(service, option)?.quetzales() ?: "Sin precio", minHeight = 78.dp,
                )
            }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    if (suggested != null && model.quantityOf(service, suggested) == 0L && options.any { model.quantityOf(service, it) > 0 }.not()) {
        Text("Por ${plural(pieces, "prenda")} le toca «${optionLabel(service, suggested)}».", style = Type.Small, color = Tone.Gris)
    }
    if (!byHand) {
        options.filter { model.quantityOf(service, it) > 0 }.forEach { option ->
            val count = (model.quantityOf(service, option) / ONE).toInt()
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("¿Cuántas de ${optionLabel(service, option).lowercase()}?".takeIf { service.unitLabel == "tina" } ?: "¿Cuántas veces ${optionLabel(service, option).lowercase()}?", Modifier.weight(1f), style = Type.Small, color = Tone.Gris)
                Stepper(count, { model.charge(service, option, it * ONE) }, max = 30)
            }
        }
    }
}

@Composable
private fun ExtraRow(model: ReceiveModel, service: ServiceType, book: PriceBook, onPrice: () -> Unit) {
    val count = (model.quantityOf(service, null) / ONE).toInt()
    val amount = model.draft.charges.firstOrNull { it.service == service.code }?.amount
    val on = count > 0
    val single = service.code == URGENT
    val detail = when {
        service.isVariable -> amount?.quetzales() ?: "Vos ponés el precio"
        else -> book.price(service, null)?.quetzales() ?: "Sin precio"
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp)
            .clickable(role = Role.Button) {
                when {
                    service.isVariable -> onPrice()
                    single && on -> model.charge(service, null, 0)
                    !on -> model.charge(service, null, ONE)
                }
            }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconChip(serviceIcon(service.code), size = 46.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(service.name.substringBefore(" ("), style = Type.Strong, color = if (on) Tone.Magenta else Tone.Tinta)
            Text(detail, style = Type.Small, color = Tone.Gris)
        }
        when {
            service.isVariable && amount != null -> IconAction(R.drawable.ic_close, "Quitar ${service.name}", Tone.Rojo) { model.chargeAmount(service, 0) }
            on && !single -> Stepper(count, { model.charge(service, null, it * ONE) }, max = 30)
            on -> Glyph(R.drawable.ic_check_circle, Tone.Magenta, 34.dp)
            else -> Glyph(R.drawable.ic_add, Tone.Magenta, 28.dp)
        }
    }
}

@Composable
private fun WeightSheet(initial: Long, price: Long?, onClose: () -> Unit, onDone: (Long) -> Unit) {
    var text by rememberSaveable { mutableStateOf(PadText.of(initial)) }
    val value = PadText.value(text)
    Sheet("¿Cuántas libras pesa?", onClose) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(text.ifEmpty { "0" }, style = Type.Huge, color = if (text.isEmpty()) Tone.Gris else Tone.Tinta)
            Text(" lb", Modifier.weight(1f).padding(bottom = 8.dp), style = Type.Title, color = Tone.Gris)
            if (price != null) Text(gt.lavaliente.app.core.Fixed2.multiply(price, value).quetzales(), style = Type.Big, color = Tone.Magenta)
        }
        Pad(text, { text = it }, maxUnits = 3)
        BigButton("Usar este peso", { onDone(value); onClose() }, enabled = value > 0)
        if (initial > 0) QuietButton("Quitar el lavado por peso", { onDone(0); onClose() }, Modifier.fillMaxWidth(), Tone.Rojo)
    }
}

// -- 4. Pago ---------------------------------------------------------------------------

private val NIT = Regex("^([Cc][Ff]|[0-9]{5,12}-?[0-9Kk]?)$")
fun nitProblem(text: String): String? = if (text.isBlank() || NIT.matches(text.trim())) null else "Revisá el NIT: solo números, o CF."

@Composable
private fun ColumnScope.PayStep(model: ReceiveModel, book: PriceBook, priced: PricedTicket, customer: Customer?, serialError: String?) {
    val access = LocalAccess.current
    val draft = model.draft
    val editing = model.editing != null
    var typing by rememberSaveable { mutableStateOf(false) }
    var more by rememberSaveable { mutableStateOf(draft.nit.isNotBlank() || draft.discount > 0) }
    var discounting by rememberSaveable { mutableStateOf(false) }

    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter).padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Panel(padding = PaddingValues(16.dp)) {
            priced.charges.forEach { line ->
                Amount(chargeLabel(line.description, line.quantity), line.amount.quetzales())
            }
            priced.discounts.forEach { Amount(it.description, "-${it.amount.quetzales()}", color = Tone.Verde) }
            Rule(Modifier.padding(vertical = 8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Total", Modifier.weight(1f), style = Type.Head)
                Text(priced.total.quetzales(), style = Type.Huge, color = Tone.Magenta)
            }
        }

        val useful = book.promotions.filter { it.code in draft.promos || estimate(it, priced) > 0 }
        useful.forEach { promotion ->
            val on = promotion.code in draft.promos
            Choice(
                "${promotion.name}: -${estimate(promotion, priced).quetzales()}", on,
                { model.change { copy(promos = if (on) promos - promotion.code else promos + promotion.code) } },
                Modifier.fillMaxWidth(), R.drawable.f_promo,
            )
        }

        if (!editing) {
            Text("¿Cuándo paga?", style = Type.Head)
            Choice("Paga al recoger", draft.pays == Pays.LATER, { model.change { copy(pays = Pays.LATER) } }, Modifier.fillMaxWidth(), R.drawable.f_bolsa)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Choice("Paga todo ya", draft.pays == Pays.ALL, { model.change { copy(pays = Pays.ALL) } }, Modifier.weight(1f), R.drawable.f_listo)
                Choice(
                    if (draft.pays == Pays.PART && draft.advance > 0) "Deja ${draft.advance.quetzales()}" else "Deja una parte",
                    draft.pays == Pays.PART, { typing = true }, Modifier.weight(1f), R.drawable.f_monedas,
                )
            }
            if (draft.pays != Pays.LATER) {
                MethodPicker(draft.method, { model.change { copy(method = it) } })
                when {
                    draft.method == Method.TRANSFER -> Field(
                        draft.reference, { value -> model.change { copy(reference = value.take(80)) } }, "Número de transferencia", placeholder = "Si lo tenés a mano",
                    )
                    draft.pays == Pays.ALL -> ChangeHelper(priced.total, model.given, { model.given = it })
                }
                if (draft.pays == Pays.PART) {
                    val left = priced.total - draft.advance
                    if (left >= 0) {
                        Text("Al recoger paga ${left.quetzales()}.", style = Type.Body, color = Tone.Gris)
                    } else {
                        Note("Deja ${(-left).quetzales()} de más. Se le devuelven cuando recoja.")
                    }
                }
            }
        }

        Field(
            draft.serial, { value -> model.change { copy(serial = value.filter { it.isLetterOrDigit() || it == '-' }.take(20)) } },
            "Número de la boleta de papel", placeholder = "Vacío si no usás talonario", keyboard = KeyboardType.Number, action = ImeAction.Done,
            error = serialError,
        )
        val next = model.suggestedSerial
        if (serialError != null && next != null && next != draft.serial) {
            QuietButton("Usar el $next", { model.change { copy(serial = next) } }, Modifier.fillMaxWidth(), Tone.Tinta)
        }

        if (!more) {
            BackLink("Más opciones: NIT, descuento, otro día", { more = true })
        } else {
            Field(
                draft.nit, { value -> model.change { copy(nit = value.trim().take(14)) } }, "NIT",
                placeholder = customer?.nit ?: "CF", capitalize = KeyboardCapitalization.Characters, action = ImeAction.Done, error = nitProblem(draft.nit),
            )
            if (access.can("orders.manual_discount")) {
                QuietButton(
                    if (draft.discount > 0) "Descuento de ${draft.discount.quetzales()}: ${draft.discountReason}" else "Hacer un descuento",
                    { discounting = true }, Modifier.fillMaxWidth(), icon = R.drawable.f_porciento,
                )
            }
            if (!editing) {
                Text("¿Qué día se recibió?", style = Type.Strong)
                DayPicker(LocalDate.parse(draft.day), { day -> model.change { copy(day = day.toString()) } })
                if (draft.day != Days.today().toString()) Note("Se cobra con los precios de ese día.")
            }
        }
    }

    if (typing) {
        MoneySheet("¿Cuánto deja?", { typing = false }, "Usar esta cantidad", initial = draft.advance) { model.change { copy(pays = Pays.PART, advance = it) } }
    }
    if (discounting) DiscountSheet(model, priced.subtotal) { discounting = false }
}

@Composable
private fun DiscountSheet(model: ReceiveModel, subtotal: Long, onClose: () -> Unit) {
    var reason by rememberSaveable { mutableStateOf(model.draft.discountReason) }
    var text by rememberSaveable { mutableStateOf(PadText.of(model.draft.discount)) }
    val value = PadText.value(text)
    Sheet("¿Cuánto se le rebaja?", onClose) {
        Text(if (text.isEmpty()) "Q0" else "Q$text", style = Type.Big, color = if (value > subtotal) Tone.Rojo else Tone.Tinta)
        Pad(text, { text = it }, key = 50.dp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Cliente frecuente", "Por el atraso", "Por un reclamo").forEach { Choice(it, reason == it, { reason = it }, minHeight = 48.dp) }
        }
        BigButton("Rebajar ${value.quetzales()}", {
            model.change { copy(discount = value, discountReason = reason.ifEmpty { "Descuento" }) }
            onClose()
        }, enabled = value in 1..subtotal)
        if (model.draft.discount > 0) {
            QuietButton("Quitar el descuento", { model.change { copy(discount = 0, discountReason = "") }; onClose() }, Modifier.fillMaxWidth(), Tone.Rojo)
        }
    }
}

// -- Listo --------------------------------------------------------------------------------

/** Ya quedó. Lo único que falta es escribir el número en la bolsa. */
@Composable
private fun ReceivedScreen(ticketId: String) {
    val core = LocalCore.current
    val nav = LocalNav.current
    val ticket = remember(ticketId) { core.tickets.one(ticketId) }.live(null).value
    BackHandler { nav.back() }
    Column(Modifier.fillMaxSize().background(Tone.Fondo).statusBarsPadding()) {
        if (ticket == null) return@Column
        // Con señal, el número llega del sistema en un segundo.
        val waiting = ticket.order.bookletSerial == null && ticket.order.dailyNumber < 0
        var offline by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(4_000)
            offline = true
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconChip(R.drawable.ic_check, Tone.VerdeSoft, 40.dp, Tone.Verde)
                Spacer(Modifier.width(12.dp))
                Text("Ropa recibida", style = Type.Title)
            }
            // El número es lo único que hay que mirar: ocupa el bloque más grande.
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Tone.Magenta)) {
                Bubbles(Modifier.matchParentSize(), Tone.Blanco, count = 10, biggest = 14.dp)
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Tag(if (waiting && !offline) "…" else ticket.folio, ticket.folioHint, Tone.Tinta, Tone.Blanco, height = 132.dp, on = Tone.Magenta)
                    Spacer(Modifier.height(22.dp))
                    Text(
                        when {
                            !waiting -> "Escribí este número en la bolsa"
                            offline -> "Sin señal todavía no hay número. Escribí el nombre en la bolsa."
                            else -> "Pidiendo su número…"
                        },
                        style = Type.Head, color = Tone.Blanco, textAlign = TextAlign.Center,
                    )
                }
            }
            Panel(padding = PaddingValues(18.dp)) {
                Text(ticket.name, style = Type.Title)
                Text(ticket.phone?.let(::phoneLabel) ?: "Sin teléfono", style = Type.Small, color = Tone.Gris)
            }
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (ticket.pieces > 0) {
                    Fact(if (ticket.pieces == 1) "Prenda" else "Prendas", "${ticket.pieces}", Tone.Tinta, Modifier.weight(1f))
                }
                when {
                    ticket.balance <= 0 -> Fact("Ya pagó", ticket.paid.quetzales(), Tone.Verde, Modifier.weight(1f))
                    ticket.paid > 0 -> Fact("Debe, dejó ${ticket.paid.quetzales()}", ticket.balance.quetzales(), Tone.Ambar, Modifier.weight(1f))
                    else -> Fact("Paga al recoger", ticket.balance.quetzales(), Tone.Ambar, Modifier.weight(1f))
                }
            }
        }
        BottomBar {
            Column(Modifier.padding(horizontal = Gutter, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                WhatsAppButton("Mandar comprobante", ticket.phone, { receiptMessage(ticket, core.catalog::garmentName) }, Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuietButton("Corregir", { nav.replace(ReceiveRoute(ticketId = ticket.id)) }, Modifier.weight(1f))
                    QuietButton("Otra boleta", { nav.replace(ReceiveRoute()) }, Modifier.weight(1f))
                }
                BigButton("Listo", { nav.back() })
            }
        }
    }
}
