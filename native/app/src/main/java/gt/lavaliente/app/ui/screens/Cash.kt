package gt.lavaliente.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import gt.lavaliente.app.R
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.capitalized
import gt.lavaliente.app.core.friendly
import gt.lavaliente.app.core.long
import gt.lavaliente.app.core.normalized
import gt.lavaliente.app.core.plural
import gt.lavaliente.app.core.quantity
import gt.lavaliente.app.core.quetzales
import gt.lavaliente.app.core.said
import gt.lavaliente.app.core.since
import gt.lavaliente.app.data.CashDay
import gt.lavaliente.app.data.Customers
import gt.lavaliente.app.data.ExpenseDraft
import gt.lavaliente.app.data.db.Expense
import gt.lavaliente.app.data.db.Method
import gt.lavaliente.app.data.db.Sale
import gt.lavaliente.app.data.db.name
import gt.lavaliente.app.data.net.jsonOf
import gt.lavaliente.app.domain.ShelfItem
import gt.lavaliente.app.domain.saleMessage
import gt.lavaliente.app.ui.LocalAccess
import gt.lavaliente.app.ui.LocalContainer
import gt.lavaliente.app.ui.LocalCore
import gt.lavaliente.app.ui.LocalNav
import gt.lavaliente.app.ui.LocalToday
import gt.lavaliente.app.ui.kit.Amount
import gt.lavaliente.app.ui.kit.Ask
import gt.lavaliente.app.ui.kit.BigButton
import gt.lavaliente.app.ui.kit.Choice
import gt.lavaliente.app.ui.kit.Empty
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
import gt.lavaliente.app.ui.kit.QuietButton
import gt.lavaliente.app.ui.kit.RoundKey
import gt.lavaliente.app.ui.kit.Rule
import gt.lavaliente.app.ui.kit.SearchBox
import gt.lavaliente.app.ui.kit.SectionTitle
import gt.lavaliente.app.ui.kit.Sheet
import gt.lavaliente.app.ui.kit.Stepper
import gt.lavaliente.app.ui.kit.rememberSpot
import gt.lavaliente.app.ui.kit.rememberTop
import gt.lavaliente.app.ui.live
import gt.lavaliente.app.ui.theme.Tone
import gt.lavaliente.app.ui.theme.Type
import java.time.LocalDate

/** El dinero de un día: cuánto debe haber en el cajón, y de dónde salió. */
@Composable
fun CashTab() {
    val core = LocalCore.current
    val nav = LocalNav.current
    val access = LocalAccess.current
    val today = LocalToday.current
    // Sin elegir otro día se está viendo hoy, también cuando «hoy» cambia.
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val day = picked?.let(LocalDate::parse) ?: today
    val iso = day.toString()
    fun see(other: LocalDate) {
        picked = other.toString().takeIf { other < today }
    }
    val cash = remember(iso) { core.till.day(day) }.live(core.till.latest).value?.takeIf { it.day == day }
    var calendar by rememberSaveable { mutableStateOf(false) }
    var sale by remember { mutableStateOf<Sale?>(null) }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(), rememberSpot(cash != null, iso),
        contentPadding = PaddingValues(start = Gutter, end = Gutter, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconAction(R.drawable.ic_chevron_left, "Día anterior") { see(day.minusDays(1)) }
                Column(
                    Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "Elegir otro día") { calendar = true }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(if (day == today) "Caja de hoy" else if (day == today.minusDays(1)) "Caja de ayer" else "Caja", style = Type.Title)
                    Text(day.long().capitalized(), style = Type.Small, color = Tone.Gris)
                }
                if (day < today) {
                    IconAction(R.drawable.ic_chevron_right, "Día siguiente") { see(day.plusDays(1)) }
                } else {
                    Spacer(Modifier.width(56.dp))
                }
            }
        }
        if (cash == null) {
            item { Loading() }
            return@LazyColumn
        }
        item { Summary(cash) }
        if (cash.closure == null && day == today) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (access.can("expenses.create")) {
                        QuietButton("Anotar gasto", { nav.open(ExpenseRoute()) }, Modifier.weight(1f), icon = R.drawable.f_gasto)
                    }
                    if (access.can("supply_sales.create")) {
                        QuietButton("Vender", { nav.open(SellRoute) }, Modifier.weight(1f), icon = R.drawable.f_jabon)
                    }
                }
            }
        }
        item {
            if (cash.closure != null) {
                Note(
                    "Este día ya está cerrado.", icon = R.drawable.f_candado, color = Tone.Verde, soft = Tone.VerdeSoft,
                    modifier = Modifier.clickable(role = Role.Button) { nav.open(CloseRoute(iso)) },
                    action = { Glyph(R.drawable.ic_chevron_right, Tone.Verde) },
                )
            } else if (access.can("daily_close.close") && !cash.isEmpty) {
                BigButton(if (day == today) "Cerrar el día" else "Cerrar este día", { nav.open(CloseRoute(iso)) }, icon = R.drawable.ic_lock)
            }
        }
        if (cash.isEmpty) {
            item { Empty(R.drawable.f_billete, "Sin movimientos", "Lo que se cobre, se venda o se gaste este día aparece aquí.") }
        }
        if (cash.payments.isNotEmpty() || cash.sales.isNotEmpty()) {
            item { SectionTitle("Entró", trailing = { Text(cash.totals.income.quetzales(), style = Type.Head, color = Tone.Verde) }) }
            item {
                Panel {
                    // Cobros y ventas juntos y por hora, que es como pasaron.
                    val rows = cash.payments.map { it.payment.paidAt to (it as Any) } + cash.sales.map { it.sale.createdAt to (it as Any) }
                    rows.sortedByDescending { it.first }.forEachIndexed { index, (at, row) ->
                        if (index > 0) Rule()
                        when (row) {
                            is gt.lavaliente.app.data.db.PaymentLine -> MoneyRow(
                                R.drawable.f_lavadora, row.customerName ?: "Cliente",
                                "Boleta ${row.folio}, ${Days.timeOf(at).friendly()}", row.payment.amount, Method.of(row.payment.method), Tone.Verde,
                                onClick = { nav.open(TicketRoute(row.payment.orderId)) },
                            )
                            is Sale -> MoneyRow(
                                R.drawable.f_jabon, row.items.joinToString(", ") { it.name.lowercase() + if (it.quantity == 100L) "" else " ×${it.quantity.quantity()}" }.capitalized(),
                                "Venta, ${Days.timeOf(at).friendly()}", row.sale.total, Method.of(row.sale.method), Tone.Verde,
                                crossed = row.sale.cancelledAt != null, onClick = { sale = row },
                            )
                        }
                    }
                }
            }
        }
        if (cash.expenses.isNotEmpty()) {
            item { SectionTitle("Gastos", trailing = { Text(cash.totals.expenses.quetzales(), style = Type.Head, color = Tone.Rojo) }) }
            item {
                Panel {
                    cash.expenses.forEachIndexed { index, expense ->
                        if (index > 0) Rule()
                        MoneyRow(
                            R.drawable.f_gasto, expense.concept,
                            when {
                                !expense.isPaid -> "Falta pagarlo"
                                expense.paidOn != null -> "Se pagó ${Days.parse(expense.paidOn).said()}"
                                else -> expense.observations
                            },
                            expense.amount, Method.of(expense.method).takeIf { expense.isPaid }, Tone.Rojo,
                            onClick = { nav.open(ExpenseRoute(expense.id)) },
                        )
                    }
                }
            }
        }
        if (cash.settled.isNotEmpty()) {
            item { SectionTitle("Gastos de antes, pagados este día") }
            item {
                Panel {
                    cash.settled.forEachIndexed { index, expense ->
                        if (index > 0) Rule()
                        MoneyRow(
                            R.drawable.f_gasto, expense.concept, Days.parse(expense.expenseDate).since().capitalized(),
                            expense.amount, Method.of(expense.method), Tone.Rojo, onClick = { nav.open(ExpenseRoute(expense.id)) },
                        )
                    }
                }
            }
        }
    }
    if (calendar) CalendarSheet(day, { calendar = false }) { see(it) }
    sale?.let { SaleSheet(it, cash?.closure != null) { sale = null } }
}

/** Lo que hay que saber del día, cada dato en su bloque y el cajón en el más grande. */
@Composable
private fun Summary(cash: CashDay) {
    val t = cash.totals
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Panel(padding = PaddingValues(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (cash.closure != null) "Quedó en el cajón" else "En el cajón debe haber", style = Type.Strong, color = Tone.Gris)
                    Text(t.drawer.quetzales(), Modifier.padding(top = 4.dp), style = Type.Huge, color = if (t.drawer < 0) Tone.Rojo else Tone.Tinta)
                }
                IconChip(R.drawable.f_caja, size = 64.dp)
            }
            if (t.drawer < 0) {
                Text("Salió más efectivo del que entró. Seguramente se pagó con dinero de otro día.", Modifier.padding(top = 6.dp), style = Type.Small, color = Tone.Gris)
            }
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Fact("Entró en efectivo", t.cashIn.quetzales(), Tone.Verde, Modifier.weight(1f))
            Fact("Salió en efectivo", if (t.cashOut > 0) "-${t.cashOut.quetzales()}" else "Q0", if (t.cashOut > 0) Tone.Rojo else Tone.Tinta, Modifier.weight(1f))
        }
        val transfers = t.transferIn > 0 || t.transferOut > 0
        if (transfers || t.pending > 0) {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (transfers) Fact("Por transferencia", (t.transferIn - t.transferOut).quetzales(), modifier = Modifier.weight(1f))
                if (t.pending > 0) Fact("Gastos sin pagar", t.pending.quetzales(), Tone.Ambar, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MoneyRow(icon: Int, title: String, detail: String?, amount: Long, method: Method?, color: Color, crossed: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 68.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(icon, if (crossed) Tone.Gris else color, 34.dp, modifier = Modifier.alpha(if (crossed) 0.45f else 1f))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.Strong, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!detail.isNullOrBlank()) Text(detail, style = Type.Small, color = Tone.Gris, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(amount.quetzales(), style = Type.Head, color = if (crossed) Tone.Gris else Tone.Tinta)
            if (crossed) Text("Anulada", style = Type.Small, color = Tone.Rojo) else if (method == Method.TRANSFER) Text("Transferencia", style = Type.Small, color = Tone.Gris)
        }
    }
}

@Composable
private fun SaleSheet(sale: Sale, closed: Boolean, onClose: () -> Unit) {
    val core = LocalCore.current
    val access = LocalAccess.current
    val notices = LocalNotices.current
    var asking by remember { mutableStateOf(false) }
    if (asking) {
        Ask("¿Anular esta venta?", "Lo vendido regresa al estante y el dinero se quita de la caja.", "Anular la venta", {
            notices.attempt {
                val done = core.till.cancelSale(sale, "Anulada en el mostrador")
                notices.done("Venta de ${sale.sale.total.quetzales()} anulada.", done.undo)
            }
        }, onClose, icon = R.drawable.f_bolsa)
        return
    }
    Sheet("Venta de ${sale.sale.total.quetzales()}", onClose) {
        Column {
            sale.items.forEach { Amount("${it.quantity.quantity()} × ${it.name}", it.amount.quetzales()) }
            sale.customer?.let { Amount("Cliente", it.fullName) }
            Amount("Pagó con", Method.of(sale.sale.method).label.lowercase())
        }
        WhatsAppButton("Mandar comprobante", sale.customer?.phone, { saleMessage(sale) }, Modifier.fillMaxWidth(), onClose)
        if (sale.sale.cancelledAt != null) {
            Note("Anulada: ${sale.sale.cancelReason ?: "sin motivo"}", color = Tone.Rojo, soft = Tone.RojoSoft)
        } else if (access.can("supply_sales.cancel") && !closed) {
            QuietButton("Anular la venta", { asking = true }, Modifier.fillMaxWidth(), Tone.Rojo, R.drawable.f_basura)
        }
    }
}

// -- gastos -----------------------------------------------------------------------------

/** Anotar un gasto: cuánto, en qué, listo. Lo que se repite está a un toque. */
@Composable
fun ExpenseScreen(expenseId: String?) {
    val core = LocalCore.current
    val nav = LocalNav.current
    val access = LocalAccess.current
    val notices = LocalNotices.current
    val container = LocalContainer.current
    val focus = LocalFocusManager.current
    var editing by remember { mutableStateOf<Expense?>(null) }
    var amount by rememberSaveable { mutableStateOf("") }
    var concept by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var method by rememberSaveable { mutableStateOf(Method.CASH) }
    var paid by rememberSaveable { mutableStateOf(true) }
    var day by rememberSaveable { mutableStateOf(Days.today().toString()) }
    var notes by rememberSaveable { mutableStateOf("") }
    var more by rememberSaveable { mutableStateOf(expenseId != null) }
    var typing by rememberSaveable { mutableStateOf(expenseId == null) }
    var voiding by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    // El día en que se debió, o el día en que se pagó, ya se cerró.
    var filed by remember { mutableStateOf<LocalDate?>(null) }
    val frequent by remember { core.till.frequentExpenses() }.live(emptyList())
    val categories by core.till.categories.live(core.till.categories.value)

    LaunchedEffect(expenseId) {
        if (expenseId == null || editing != null) return@LaunchedEffect
        core.till.expense(expenseId)?.let {
            editing = it
            amount = PadText.of(it.amount)
            concept = it.concept
            category = it.categoryId
            method = Method.of(it.method)
            paid = it.status == "paid"
            day = it.expenseDate
            notes = it.observations.orEmpty()
            filed = listOf(it.expenseDate, it.drawerDay).firstOrNull { day -> core.till.isClosed(day) }?.let(Days::parse)
        }
    }

    val value = PadText.value(amount)
    val allowed = expenseId == null || access.can("expenses.update")
    val readOnly = !allowed || filed != null
    // De un día cerrado solo queda una cosa por anotar: que ya se pagó.
    val settles = allowed && filed != null && editing?.isPaid == false
    // El concepto ya dice de qué categoría es, si alguna vez se anotó igual.
    val known = frequent.firstOrNull { normalized(it.concept) == normalized(concept) }?.categoryId
        ?: categories.firstOrNull { it.isActive && normalized(it.name) in normalized(concept).ifEmpty { "-" } }?.id

    fun save() {
        if (busy) return
        busy = true
        focus.clearFocus()
        val draft = ExpenseDraft(concept.trim(), value, day, method, paid, category ?: known, notes.trim().ifEmpty { null })
        notices.attempt({ busy = false }) {
            val before = editing
            if (before != null) {
                val done = core.till.correct(before, draft)
                nav.back()
                notices.done("Gasto corregido.", done.undo)
            } else {
                val done = core.till.spend(draft)
                nav.back()
                notices.done("Gasto de ${value.quetzales()} anotado.", done.undo)
            }
        }
    }

    fun settle() {
        val expense = editing ?: return
        if (busy) return
        busy = true
        notices.attempt({ busy = false }) {
            val done = core.till.markPaid(expense, method)
            nav.back()
            notices.done("${expense.concept}: pagado.", done.undo)
        }
    }

    Page(
        if (expenseId == null) "Anotar un gasto" else "Gasto", { nav.back() },
        bottom = if (settles) ({
            BigButton("Ya se pagó, ${method.label.lowercase()}", ::settle, busy = busy, icon = R.drawable.ic_check)
        }) else if (readOnly) null else ({
            BigButton(
                when {
                    value <= 0 -> "Falta cuánto fue"
                    concept.isBlank() -> "Falta en qué se gastó"
                    expenseId != null -> "Guardar cambios"
                    else -> "Anotar gasto de ${value.quetzales()}"
                },
                ::save, enabled = value > 0 && concept.isNotBlank(), busy = busy, icon = R.drawable.ic_check,
            )
        }),
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val closed = filed
            when {
                settles && closed != null -> Note("La caja ${closed.since()} ya se cerró. Lo único que falta anotar es con qué se pagó.", icon = R.drawable.f_candado)
                !allowed -> Note("Solo un administrador puede cambiar un gasto ya anotado.", icon = R.drawable.f_candado)
                closed != null -> Note("La caja ${closed.since()} ya se cerró, así que este gasto ya no cambia.", icon = R.drawable.f_candado)
            }
            Panel(padding = PaddingValues(16.dp), onClick = if (readOnly) null else ({ typing = true; focus.clearFocus() })) {
                Text("¿Cuánto fue?", style = Type.Strong, color = Tone.Gris)
                Text(if (amount.isEmpty()) "Q0" else "Q$amount", style = Type.Huge, color = if (value > 0) Tone.Tinta else Tone.Gris)
            }
            Text("¿En qué?", style = Type.Head)
            if (!readOnly && frequent.isNotEmpty() && expenseId == null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    frequent.take(6).forEach { item ->
                        Choice(item.concept, normalized(concept) == normalized(item.concept), {
                            concept = item.concept
                            category = item.categoryId
                            typing = value <= 0
                        }, minHeight = 50.dp)
                    }
                }
            }
            Field(
                concept, { concept = it.take(160); typing = false }, "Escribilo", placeholder = "Gas, bolsas, almuerzo…", action = ImeAction.Done,
                onAction = { focus.clearFocus() },
            )
            MethodPicker(method, { if (!readOnly || settles) method = it })
            if (!more) {
                BackLink("Más opciones: otro día, falta pagarlo, categoría", { more = true })
            } else {
                Text("¿Ya se pagó?", style = Type.Strong)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Choice("Ya se pagó", paid, { if (!readOnly) paid = true }, Modifier.weight(1f))
                    Choice("Falta pagarlo", !paid, { if (!readOnly) paid = false }, Modifier.weight(1f))
                }
                Text("¿Qué día?", style = Type.Strong)
                DayPicker(LocalDate.parse(day), { if (!readOnly) day = it.toString() })
                Text("Categoría", style = Type.Strong)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    categories.filter { it.isActive || it.id == category }.forEach { item ->
                        Choice(item.name, (category ?: known) == item.id, { if (!readOnly) category = item.id }, minHeight = 50.dp)
                    }
                }
                Field(notes, { if (!readOnly) notes = it.take(500) }, "Detalle", placeholder = "Número de factura, quién lo compró…", action = ImeAction.Done)
                if (expenseId != null && filed == null && access.can("expenses.void")) {
                    QuietButton("Borrar este gasto", { voiding = true }, Modifier.fillMaxWidth(), Tone.Rojo, R.drawable.f_basura)
                }
            }
        }
    }
    if (typing && !readOnly) {
        AmountSheet(amount, { amount = it }, "¿Cuánto fue?") { typing = false }
    }
    if (voiding) {
        Ask("¿Borrar este gasto?", "Deja de contar en la caja de ese día.", "Borrar el gasto", {
            notices.attempt {
                container.api.delete("expenses/$expenseId", jsonOf("reason" to "Anotado por error"))
                core.sync.runOnce()
                nav.back()
                notices.say("Gasto borrado.")
            }
        }, { voiding = false })
    }
}

@Composable
private fun AmountSheet(text: String, onText: (String) -> Unit, title: String, onClose: () -> Unit) {
    Sheet(title, onClose) {
        Text(if (text.isEmpty()) "Q0" else "Q$text", style = Type.Huge, color = if (text.isEmpty()) Tone.Gris else Tone.Tinta)
        Pad(text, onText)
        BigButton("Seguir", onClose, enabled = PadText.value(text) > 0)
    }
}

// -- ventas de mostrador --------------------------------------------------------------------

/** Vender jabón, cloro o lo que haya en el estante. */
@Composable
fun SellScreen() {
    val core = LocalCore.current
    val nav = LocalNav.current
    val access = LocalAccess.current
    val notices = LocalNotices.current
    val shelf = remember { core.till.shelf }.live(null).value
    var cart by rememberSaveable { mutableStateOf(mapOf<String, Int>()) }
    var paying by rememberSaveable { mutableStateOf(false) }
    var method by rememberSaveable { mutableStateOf(Method.CASH) }
    var reference by rememberSaveable { mutableStateOf("") }
    var given by rememberSaveable { mutableStateOf<Long?>(null) }
    var customerId by rememberSaveable { mutableStateOf<String?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val customers by core.customers.all.live(core.customers.all.value)
    val items = shelf.orEmpty().filter { it.product.isActive && it.price != null }
    val chosen = items.mapNotNull { item -> cart[item.product.id]?.takeIf { it > 0 }?.let { item to it } }
    val total = chosen.sumOf { (item, count) -> item.cost(count * 100L) }

    fun sell() {
        if (busy) return
        busy = true
        notices.attempt({ busy = false }) {
            val done = core.till.sell(chosen, method, reference.trim().ifEmpty { null }.takeIf { method == Method.TRANSFER }, customerId)
            nav.back()
            notices.done("Venta de ${total.quetzales()} guardada.", done.undo)
        }
    }

    Page(
        "¿Qué se lleva?", { nav.back() },
        bottom = if (chosen.isEmpty()) null else ({
            BigButton("Cobrar ${total.quetzales()}", { paying = true })
        }),
    ) {
        when {
            shelf == null -> Loading()
            items.isEmpty() -> Empty(R.drawable.f_insumos, "No hay nada para vender", "Cuando entre producto con precio de venta va a aparecer aquí.") {
                if (access.can("inventory.manage")) QuietButton("Ir a insumos", { nav.open(ShelfRoute) })
            }
            else -> LazyColumn(
                Modifier.weight(1f), contentPadding = PaddingValues(horizontal = Gutter, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(items, key = { it.product.id }) { item ->
                    val count = cart[item.product.id] ?: 0
                    Panel {
                        Row(
                            Modifier.fillMaxWidth().clickable(role = Role.Button) { cart = cart + (item.product.id to count + 1) }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ProductPicture(item.product, 72.dp)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.product.name, style = Type.Strong)
                                Text(item.price!!.quetzales(), style = Type.Title, color = Tone.Tinta)
                                Text(leftLabel(item), style = Type.Small, color = if (item.forSale < 300) Tone.Ambar else Tone.Gris)
                            }
                            if (count == 0) {
                                RoundKey(R.drawable.ic_add, "Agregar ${item.product.name}") { cart = cart + (item.product.id to 1) }
                            } else {
                                Stepper(count, { cart = cart + (item.product.id to it) })
                            }
                        }
                    }
                }
            }
        }
    }
    if (paying) {
        Sheet("Son ${total.quetzales()}", { paying = false }) {
            chosen.firstOrNull { (item, count) -> item.forSale < count * 100L }?.let { (item, _) ->
                Note("Según el sistema quedan ${item.forSale.quantity()} de ${item.product.name.lowercase()}. Si tenés más en el estante, pedí que corrijan el conteo.")
            }
            MethodPicker(method, { method = it })
            if (method == Method.CASH) ChangeHelper(total, given, { given = it }) else Field(reference, { reference = it.take(80) }, "Número de transferencia", placeholder = "Si lo tenés a mano")
            val buyer = customers.firstOrNull { it.id == customerId }
            QuietButton(buyer?.let { "Cliente: ${it.fullName}" } ?: "Anotar quién compró", { picking = true }, Modifier.fillMaxWidth(), icon = R.drawable.f_cliente)
            BigButton("Cobrar y terminar", { paying = false; sell() }, icon = R.drawable.ic_check)
        }
    }
    if (picking) PickCustomerSheet({ picking = false }) { customerId = it }
}

fun leftLabel(item: ShelfItem): String = when {
    item.available <= 0 -> "No queda nada"
    else -> {
        val whole = item.available % 100 == 0L
        if (whole) "Quedan ${unitLabel((item.available / 100).toInt(), item.product.unit)}" else "Quedan ${item.available.quantity()} ${item.product.unit}"
    }
}

/** `1 bote`, `4 botes`, `2 galones`. */
fun unitLabel(count: Int, unit: String): String {
    val clean = unit.trim().lowercase()
    val many = when {
        clean.endsWith("ón") -> clean.dropLast(2) + "ones"
        clean.last() in "aeiou" -> clean + "s"
        clean.endsWith("s") -> clean
        else -> clean + "es"
    }
    return plural(count, clean, many)
}

/** Elegir a alguien ya registrado. */
@Composable
fun PickCustomerSheet(onClose: () -> Unit, onPick: (String?) -> Unit) {
    val core = LocalCore.current
    val all by core.customers.all.live(core.customers.all.value)
    var text by rememberSaveable { mutableStateOf("") }
    val found = remember(all, text) { Customers.filter(all.filter { it.isActive }, normalized(text)).take(20) }
    Sheet("¿Quién?", onClose) {
        SearchBox(text, { text = it }, "Nombre o teléfono")
        if (found.isEmpty()) {
            Nobody(text, "No hace falta registrarlo: la venta se guarda igual.") {
                QuietButton("Vender sin anotar a nadie", { onPick(null); onClose() }, Modifier.fillMaxWidth())
            }
        }
        LazyColumn(Modifier.heightIn(max = 380.dp), rememberTop(text), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(found, key = { it.id }) { PersonRow(it) { onPick(it.id); onClose() } }
        }
    }
}
