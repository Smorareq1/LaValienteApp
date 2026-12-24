package gt.lavaliente.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import gt.lavaliente.app.Core
import gt.lavaliente.app.R
import gt.lavaliente.app.core.Cents
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.capitalized
import gt.lavaliente.app.core.long
import gt.lavaliente.app.core.monthName
import gt.lavaliente.app.core.plural
import gt.lavaliente.app.core.quetzales
import gt.lavaliente.app.core.short
import gt.lavaliente.app.core.weekday
import gt.lavaliente.app.data.db.ServiceIncome
import gt.lavaliente.app.data.db.TopCustomer
import gt.lavaliente.app.ui.LocalCore
import gt.lavaliente.app.ui.LocalNav
import gt.lavaliente.app.ui.kit.Amount
import gt.lavaliente.app.ui.kit.Empty
import gt.lavaliente.app.ui.kit.Fact
import gt.lavaliente.app.ui.kit.Gutter
import gt.lavaliente.app.ui.kit.IconAction
import gt.lavaliente.app.ui.kit.LinkRow
import gt.lavaliente.app.ui.kit.Loading
import gt.lavaliente.app.ui.kit.Page
import gt.lavaliente.app.ui.kit.Panel
import gt.lavaliente.app.ui.kit.Rule
import gt.lavaliente.app.ui.kit.SectionTitle
import gt.lavaliente.app.ui.kit.Segments
import gt.lavaliente.app.ui.live
import gt.lavaliente.app.ui.theme.Tone
import gt.lavaliente.app.ui.theme.Type
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** Una semana de lunes a domingo, o un mes, tantos períodos atrás. */
data class Span(val month: Boolean, val back: Int) {
    val from: LocalDate
    val to: LocalDate

    init {
        val today = Days.today()
        if (month) {
            from = today.withDayOfMonth(1).minusMonths(back.toLong())
            to = from.plusMonths(1).minusDays(1)
        } else {
            from = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(back.toLong())
            to = from.plusDays(6)
        }
    }

    val label: String get() = when {
        month && back == 0 -> "Este mes"
        month -> "${from.monthName().capitalized()} ${from.year}"
        back == 0 -> "Esta semana"
        back == 1 -> "La semana pasada"
        else -> "${from.short()} al ${to.short()}"
    }
}

private class Figures(
    val income: Map<LocalDate, Cents>,
    val cash: Cents,
    val transfer: Cents,
    val expenses: Map<String, Cents>,
    val services: List<ServiceIncome>,
    val customers: List<TopCustomer>,
) {
    val incomeTotal = income.values.sum()
    val expenseTotal = expenses.values.sum()
    val net = incomeTotal - expenseTotal
}

/** Todo sale de lo que ya está en el teléfono: funciona sin señal. */
private fun Core.figures(span: Span): Flow<Figures> {
    val from = span.from.toString()
    val to = span.to.toString()
    val dao = db.cash()
    return combine(
        dao.paid(Days.startOf(span.from), Days.startOf(span.to.plusDays(1))),
        dao.salesBetween(from, to),
        dao.expensesBetween(from, to),
        dao.byService(from, to),
        dao.topCustomers(from, to),
    ) { paid, sales, expenses, services, customers ->
        val days = HashMap<LocalDate, Cents>()
        paid.forEach { days.merge(Days.of(it.paidAt), it.amount, Long::plus) }
        sales.forEach { days.merge(Days.parse(it.saleDate), it.total, Long::plus) }
        val names = till.categories.value.associate { it.id to it.name }
        val transfer = paid.filter { it.method == "transfer" }.sumOf { it.amount } + sales.filter { it.method == "transfer" }.sumOf { it.total }
        Figures(
            income = days,
            cash = days.values.sum() - transfer,
            transfer = transfer,
            expenses = expenses.groupBy { names[it.categoryId] ?: "Otros" }.mapValues { (_, list) -> list.sumOf { it.amount } },
            services = services,
            customers = customers,
        )
    }
}

/** Cómo va el negocio, sin tablas: cuánto quedó, qué días, de qué y en qué se fue. */
@Composable
fun ReportsScreen() {
    val core = LocalCore.current
    val nav = LocalNav.current
    var month by rememberSaveable { mutableStateOf(false) }
    var back by rememberSaveable { mutableIntStateOf(0) }
    val span = Span(month, back)
    val now = remember(span) { core.figures(span) }.live(null).value
    val previous = remember(span) { core.figures(Span(month, back + 1)) }.live(null).value

    Page("Cómo vamos", { nav.back() }) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Segments(listOf(false, true), month, { if (it) "Por mes" else "Por semana" }, { month = it; back = 0 })
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconAction(R.drawable.ic_chevron_left, "Antes") { back++ }
                Text(span.label, Modifier.weight(1f), style = Type.Title, textAlign = TextAlign.Center)
                if (back > 0) IconAction(R.drawable.ic_chevron_right, "Después") { back-- } else Spacer(Modifier.width(56.dp))
            }
            if (now == null) {
                Loading()
                return@Column
            }
            if (now.incomeTotal == 0L && now.expenseTotal == 0L) {
                Empty(R.drawable.f_grafica, "Sin movimientos", "En estas fechas no se cobró ni se gastó nada.")
                return@Column
            }
            Panel(padding = PaddingValues(18.dp)) {
                Text("Quedaron", style = Type.Strong, color = Tone.Gris)
                Text(now.net.quetzales(), style = Type.Huge, color = if (now.net < 0) Tone.Rojo else Tone.Tinta)
                comparison(now, previous, span)?.let { Text(it, Modifier.padding(top = 4.dp), style = Type.Small, color = Tone.Gris) }
            }
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Fact("Entró", now.incomeTotal.quetzales(), Tone.Verde, Modifier.weight(1f))
                Fact("Se gastó", now.expenseTotal.quetzales(), Tone.Rojo, Modifier.weight(1f))
            }
            if (now.incomeTotal > 0) {
                SectionTitle("Lo que entró cada día")
                DailyBars(span, now.income)
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Fact("En efectivo", now.cash.quetzales(), modifier = Modifier.weight(1f))
                    Fact("Por transferencia", now.transfer.quetzales(), modifier = Modifier.weight(1f))
                }
            }
            if (now.services.isNotEmpty()) {
                SectionTitle("Lo que más se pide")
                Ranking(now.services.map { it.description.substringBefore(" (") to it.amount })
            }
            if (now.expenses.isNotEmpty()) {
                SectionTitle("En qué se fue")
                Ranking(now.expenses.entries.sortedByDescending { it.value }.map { it.key to it.value })
            }
            if (now.customers.isNotEmpty()) {
                SectionTitle("Los que más vienen")
                Panel {
                    now.customers.forEachIndexed { index, person ->
                        if (index > 0) Rule()
                        LinkRow(R.drawable.f_cliente, person.fullName, { nav.open(CustomerRoute(person.id)) }, plural(person.tickets, "boleta"), value = person.amount.quetzales())
                    }
                }
            }
        }
    }
}

private fun comparison(now: Figures, before: Figures?, span: Span): String? {
    if (before == null || before.incomeTotal == 0L) return null
    val other = if (span.month) "el mes anterior" else "la semana anterior"
    // Un período que va a la mitad siempre "pierde": se compara cuando ya terminó.
    if (span.back == 0) return "En $other entraron ${before.incomeTotal.quetzales()}."
    val change = now.incomeTotal - before.incomeTotal
    return when {
        change > 0 -> "Entraron ${change.quetzales()} más que $other."
        change < 0 -> "Entraron ${(-change).quetzales()} menos que $other."
        else -> "Entró lo mismo que $other."
    }
}

/**
 * Una barra por día. Se rotula solo el mejor día, o el que se toque; el resto se
 * compara por la altura.
 */
@Composable
private fun DailyBars(span: Span, income: Map<LocalDate, Cents>) {
    val days = generateSequence(span.from) { it.plusDays(1) }.takeWhile { it <= span.to }.toList()
    val top = days.maxByOrNull { income[it] ?: 0 }
    val max = income[top] ?: 1
    var picked by remember(span) { mutableStateOf<LocalDate?>(null) }
    val shown = picked ?: top
    Panel(padding = PaddingValues(16.dp)) {
        if (shown != null) {
            Text((income[shown] ?: 0).quetzales(), style = Type.Big)
            Text((if (picked == null) "El mejor día: " else "") + shown.long(), style = Type.Small, color = Tone.Gris)
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth().height(150.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            days.forEach { day ->
                val amount = income[day] ?: 0
                // El toque abarca toda la columna: la barra puede ser muy bajita.
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { picked = day }
                        .semantics { contentDescription = "${day.long()}: ${amount.quetzales()}" },
                    Alignment.BottomCenter,
                ) {
                    if (amount > 0) {
                        Box(
                            Modifier.widthIn(max = 24.dp).fillMaxWidth().fillMaxHeight((amount.toFloat() / max).coerceIn(0.02f, 1f))
                                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                .background(if (day == shown) Tone.Magenta else BAR),
                        )
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Tone.Linea))
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            if (span.month) {
                listOf(1, 8, 15, 22, 29).filter { it <= days.size }.forEachIndexed { index, number ->
                    val until = listOf(1, 8, 15, 22, 29, days.size + 1).filter { it > number }.min().coerceAtMost(days.size + 1)
                    Text("$number", Modifier.weight((until - number).toFloat()), style = Type.Small, color = Tone.Gris)
                }
            } else {
                days.forEach { Text(it.weekday().take(3).capitalized(), Modifier.weight(1f), style = Type.Small, color = Tone.Gris, textAlign = TextAlign.Center) }
            }
        }
    }
}

/** El mismo fucsia, más claro: los días que no se están mirando. */
private val BAR = androidx.compose.ui.graphics.Color(0xFFEC9CC6)

/** Nombre, cantidad y una barra para compararlas de un vistazo. */
@Composable
private fun Ranking(rows: List<Pair<String, Cents>>) {
    val shown = if (rows.size <= 7) rows else rows.take(6) + ("Lo demás" to rows.drop(6).sumOf { it.second })
    val max = shown.maxOf { it.second }.coerceAtLeast(1)
    Panel(padding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
        shown.forEach { (name, amount) ->
            Column(Modifier.padding(vertical = 6.dp)) {
                Amount(name, amount.quetzales())
                Box(
                    Modifier.fillMaxWidth((amount.toFloat() / max).coerceIn(0.01f, 1f)).height(8.dp)
                        .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)).background(BAR),
                )
            }
        }
    }
}
