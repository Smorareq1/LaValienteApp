package gt.lavaliente.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import gt.lavaliente.app.R
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.capitalized
import gt.lavaliente.app.core.friendly
import gt.lavaliente.app.core.long
import gt.lavaliente.app.core.monthName
import gt.lavaliente.app.core.plural
import gt.lavaliente.app.core.quetzales
import gt.lavaliente.app.data.CashDay
import gt.lavaliente.app.data.db.DailyClosure
import gt.lavaliente.app.data.net.friendly
import gt.lavaliente.app.data.net.jsonOf
import gt.lavaliente.app.data.net.strings
import gt.lavaliente.app.domain.Bills
import gt.lavaliente.app.domain.closureMessage
import gt.lavaliente.app.ui.LocalAccess
import gt.lavaliente.app.ui.LocalContainer
import gt.lavaliente.app.ui.LocalCore
import gt.lavaliente.app.ui.LocalNav
import gt.lavaliente.app.ui.kit.Amount
import gt.lavaliente.app.ui.kit.BigButton
import gt.lavaliente.app.ui.kit.Choice
import gt.lavaliente.app.ui.kit.Empty
import gt.lavaliente.app.ui.kit.Field
import gt.lavaliente.app.ui.kit.Glyph
import gt.lavaliente.app.ui.kit.Gutter
import gt.lavaliente.app.ui.kit.IconChip
import gt.lavaliente.app.ui.kit.LinkRow
import gt.lavaliente.app.ui.kit.Loading
import gt.lavaliente.app.ui.kit.LocalNotices
import gt.lavaliente.app.ui.kit.Note
import gt.lavaliente.app.ui.kit.Page
import gt.lavaliente.app.ui.kit.Panel
import gt.lavaliente.app.ui.kit.QuietButton
import gt.lavaliente.app.ui.kit.Rule
import gt.lavaliente.app.ui.kit.SectionTitle
import gt.lavaliente.app.ui.kit.Segments
import gt.lavaliente.app.ui.kit.Sheet
import gt.lavaliente.app.ui.kit.Stepper
import gt.lavaliente.app.ui.live
import gt.lavaliente.app.ui.theme.Tone
import gt.lavaliente.app.ui.theme.Type
import java.time.LocalDate

/**
 * Cerrar el día: contar el cajón, ver si cuadra, cerrar.
 *
 * Nada de sumar a mano. Se dice cuántos billetes hay de cada uno —o el total, si
 * ya se contó— y la app hace la cuenta y la compara.
 */
@Composable
fun CloseScreen(dayText: String?) {
    val core = LocalCore.current
    val nav = LocalNav.current
    val day = remember(dayText) { dayText?.let(LocalDate::parse) ?: Days.today() }
    val cash = remember(day) { core.till.day(day) }.live(null).value
    when {
        cash == null -> Page("Cerrar el día", { nav.back() }) { Loading() }
        cash.closure != null -> Page("Día cerrado", { nav.back() }) { Closed(cash.closure) }
        else -> Counting(day, cash)
    }
}

@Composable
private fun Counting(day: LocalDate, cash: CashDay) {
    val core = LocalCore.current
    val nav = LocalNav.current
    val container = LocalContainer.current
    val notices = LocalNotices.current
    var byBill by rememberSaveable { mutableStateOf(true) }
    var counts by rememberSaveable { mutableStateOf(mapOf<Long, Int>()) }
    var total by rememberSaveable { mutableStateOf<Long?>(null) }
    var fund by rememberSaveable { mutableLongStateOf(container.prefs.drawerFund) }
    var skipped by rememberSaveable { mutableStateOf(false) }
    var changingFund by rememberSaveable { mutableStateOf(false) }
    var typingTotal by rememberSaveable { mutableStateOf(false) }
    var typingBill by rememberSaveable { mutableStateOf<Long?>(null) }
    var notes by rememberSaveable { mutableStateOf("") }
    var warnings by remember { mutableStateOf<List<String>?>(null) }
    var failure by remember { mutableStateOf<Throwable?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }

    // Lo que falte por subir entra antes de contar: si no, el cierre sale corto.
    LaunchedEffect(day, attempt) {
        failure = null
        warnings = null
        try {
            core.sync.runOnce()
            warnings = container.api.getObject("daily-close/preview", "close_date" to day).strings("warnings")
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: Exception) {
            failure = error
        }
    }
    val waiting by core.db.outbox().all().live(emptyList())

    val counted: Long? = when {
        skipped -> null
        byBill -> counts.entries.sumOf { (bill, count) -> bill * count }.takeIf { counts.values.any { it > 0 } }
        else -> total
    }
    val expected = cash.totals.drawer + fund
    val difference = counted?.minus(expected)

    fun close() {
        if (busy) return
        busy = true
        notices.attempt({ busy = false }) {
            val count = when {
                counted == null || difference == null -> null
                difference == 0L -> "Se contó ${counted.quetzales()} y cuadra."
                difference > 0 -> "Se contó ${counted.quetzales()}: sobran ${difference.quetzales()}."
                else -> "Se contó ${counted.quetzales()}: faltan ${(-difference).quetzales()}."
            }
            val text = listOfNotNull(count, notes.trim().ifEmpty { null }).joinToString(" ").ifEmpty { null }
            container.api.post("daily-close", jsonOf("close_date" to "$day", "notes" to text))
            container.prefs.drawerFund = fund
            core.sync.runOnce()
            notices.say("Cerraste ${if (day == Days.today()) "el día de hoy" else "el ${day.long()}"}.")
        }
    }

    Page(
        "Cerrar el día", { nav.back() },
        bottom = {
            val error = failure
            when {
                error != null -> Note(
                    if (error is gt.lavaliente.app.data.net.Offline) "Para cerrar el día hace falta internet." else error.friendly(),
                    color = Tone.Rojo, soft = Tone.RojoSoft,
                ) { QuietButton("Reintentar", { attempt++ }) }
                counted != null && difference != null -> {
                    val (color, soft, text) = when {
                        difference == 0L -> Triple(Tone.Verde, Tone.VerdeSoft, "Cuadra exacto.")
                        difference > 0 -> Triple(Tone.Ambar, Tone.AmbarSoft, "Sobran ${difference.quetzales()}. Puede que falte anotar un cobro.")
                        else -> Triple(Tone.Rojo, Tone.RojoSoft, "Faltan ${(-difference).quetzales()}. Puede que falte anotar un gasto.")
                    }
                    Note(
                        "Contaste ${counted.quetzales()}. $text", color = color, soft = soft,
                        icon = if (difference == 0L) R.drawable.f_listo else R.drawable.f_alerta,
                    )
                }
            }
            BigButton(
                when {
                    warnings == null && failure == null -> "Revisando el día…"
                    counted == null && !skipped -> "Contá el dinero para cerrar"
                    else -> "Cerrar el día"
                },
                ::close, icon = R.drawable.ic_lock,
                enabled = warnings != null && (counted != null || skipped), busy = busy || (warnings == null && failure == null),
            )
        },
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(day.long().capitalized(), style = Type.Head, color = Tone.Gris)
            if (waiting.isNotEmpty() && warnings != null) {
                Note("Hay ${plural(waiting.size, "cambio")} de este teléfono sin subir. Lo que falte no va a contar en el cierre.", color = Tone.Rojo, soft = Tone.RojoSoft)
            }
            Panel(padding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("En el cajón debe haber", style = Type.Strong, color = Tone.Gris)
                        Text(expected.quetzales(), style = Type.Huge)
                    }
                    IconChip(R.drawable.f_caja, size = 60.dp)
                }
                Amount("Amaneció con", fund.quetzales())
                Amount("Entró en efectivo", cash.totals.cashIn.quetzales(), color = Tone.Verde)
                if (cash.totals.cashOut > 0) Amount("Salió en efectivo", "-${cash.totals.cashOut.quetzales()}", color = Tone.Rojo)
                BackLink("Cambiar con cuánto amaneció", { changingFund = true })
            }

            if (skipped) {
                Note("Se va a cerrar sin contar el dinero.") { QuietButton("Sí contar", { skipped = false }) }
            } else {
                SectionTitle("¿Cuánto hay?")
                Segments(listOf(true, false), byBill, { if (it) "Contar billetes" else "Escribir el total" }, {
                    byBill = it
                    if (!it) typingTotal = true
                })
                if (byBill) {
                    Panel {
                        Bills.ALL.forEachIndexed { index, bill ->
                            if (index > 0) Rule()
                            val count = counts[bill] ?: 0
                            Row(Modifier.fillMaxWidth().heightIn(min = 66.dp).padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Glyph(if (bill >= 500) R.drawable.f_billete else R.drawable.f_monedas, Tone.Tinta, 32.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "Escribir cuántos") { typingBill = bill }) {
                                    Text(billName(bill), style = Type.Strong)
                                    if (count > 0) Text((bill * count).quetzales(), style = Type.Small, color = Tone.Gris)
                                }
                                Stepper(count, { counts = counts + (bill to it) }, max = 999, onType = { typingBill = bill })
                            }
                        }
                    }
                    Text("Si son muchos, tocá el número para escribirlo.", style = Type.Small, color = Tone.Gris)
                } else {
                    Panel(padding = PaddingValues(16.dp), onClick = { typingTotal = true }) {
                        Text("Hay en el cajón", style = Type.Strong, color = Tone.Gris)
                        Text((total ?: 0).quetzales(), style = Type.Huge, color = if (total == null) Tone.Gris else Tone.Tinta)
                    }
                }
                if (counted == null) BackLink("Cerrar sin contar", { skipped = true }, Tone.Gris)
            }
            if (counted != null || skipped) {
                Field(notes, { notes = it.take(500) }, "¿Algo que explicar?", placeholder = "Opcional", single = false, action = ImeAction.Default)
            }
            val said = warnings.orEmpty()
            said.mapNotNull(::warningText).forEach { Note(it) }
            pendingClothes(said)?.let { Text(it, style = Type.Small, color = Tone.Gris) }
            Text("Después de cerrar ya no se puede anotar nada en este día.", style = Type.Small, color = Tone.Gris)
        }
    }
    if (changingFund) FundSheet(fund, { changingFund = false }) { fund = it }
    if (typingTotal) MoneySheet("¿Cuánto hay en el cajón?", { typingTotal = false }, "Usar esta cantidad", initial = total ?: 0) { total = it }
    typingBill?.let { bill -> BillSheet(bill, counts[bill] ?: 0, { typingBill = null }) { counts = counts + (bill to it) } }
}

private fun billName(bill: Long): String = if (bill >= 100) "De ${bill.quetzales()}" else "De $bill centavos"

/** Para cuando son muchos: treinta monedas no se cuentan a toques. */
@Composable
private fun BillSheet(bill: Long, initial: Int, onClose: () -> Unit, onDone: (Int) -> Unit) {
    var text by rememberSaveable { mutableStateOf(if (initial == 0) "" else "$initial") }
    val count = text.toIntOrNull() ?: 0
    Sheet("¿Cuántos hay ${billName(bill).replaceFirstChar { it.lowercase() }}?", onClose) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$count", Modifier.weight(1f), style = Type.Huge, color = if (count == 0) Tone.Gris else Tone.Tinta)
            Text((bill * count).quetzales(), style = Type.Big, color = Tone.Magenta)
        }
        gt.lavaliente.app.ui.kit.Pad(text, { text = it.replace(".", "") }, maxUnits = 3)
        BigButton("Listo", { onDone(count); onClose() })
    }
}

@Composable
private fun FundSheet(initial: Long, onClose: () -> Unit, onDone: (Long) -> Unit) {
    var text by rememberSaveable { mutableStateOf(gt.lavaliente.app.ui.kit.PadText.of(initial)) }
    Sheet("¿Con cuánto amaneció el cajón?", onClose) {
        Text("El cambio que se deja de un día para otro.", style = Type.Body, color = Tone.Gris)
        Text(if (text.isEmpty()) "Q0" else "Q$text", style = Type.Huge)
        gt.lavaliente.app.ui.kit.Pad(text, { text = it })
        BigButton("Usar esta cantidad", { onDone(gt.lavaliente.app.ui.kit.PadText.value(text)); onClose() })
    }
}

/** Los avisos viajan como `código:valor`; la frase se escribe aquí. */
private fun warningText(raw: String): String? {
    val code = raw.substringBefore(':')
    val value = raw.substringAfter(':', "")
    val money = gt.lavaliente.app.core.Fixed2.parse(value)?.quetzales() ?: value
    return when (code) {
        "pending_expenses" -> "Hay $money en gastos que todavía no se han pagado."
        "reopened" -> "Este día ya se había cerrado una vez y se volvió a abrir."
        else -> null
    }
}

/** La ropa que queda en la tienda no es un problema: se cuenta, no se avisa. */
private fun pendingClothes(warnings: List<String>): String? {
    val tickets = warnings.firstOrNull { it.startsWith("open_tickets:") }?.substringAfter(':')?.toIntOrNull() ?: return null
    val money = warnings.firstOrNull { it.startsWith("uncollected:") }?.substringAfter(':')?.let(gt.lavaliente.app.core.Fixed2::parse)
    return "${plural(tickets, "boleta")} de este día ${if (tickets == 1) "sigue" else "siguen"} aquí" +
        (money?.let { ", con ${it.quetzales()} por cobrar" } ?: "") + "."
}

@Composable
private fun ColumnScope.Closed(closure: DailyClosure) {
    val container = LocalContainer.current
    val core = LocalCore.current
    val access = LocalAccess.current
    val notices = LocalNotices.current
    var opening by rememberSaveable { mutableStateOf(false) }
    val day = Days.parse(closure.closeDate)
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Note(
            "${day.long().capitalized()}." + (closure.closedAt?.let { " Se cerró ${Days.of(it).friendly()} a las ${Days.timeOf(it).friendly()}." } ?: ""),
            icon = R.drawable.f_candado, color = Tone.Verde, soft = Tone.VerdeSoft,
        )
        Panel(padding = PaddingValues(16.dp)) {
            Text("Quedó del día", style = Type.Strong, color = Tone.Gris)
            Text(closure.netTotal.quetzales(), style = Type.Huge, color = if (closure.netTotal < 0) Tone.Rojo else Tone.Verde)
            Rule(Modifier.padding(vertical = 8.dp))
            Amount("Lavandería", closure.ordersIncome.quetzales())
            Amount("Insumos vendidos", closure.suppliesIncome.quetzales())
            Amount("Gastos", if (closure.expensesTotal > 0) "-${closure.expensesTotal.quetzales()}" else "Q0", color = Tone.Rojo)
        }
        Panel(padding = PaddingValues(16.dp)) {
            Amount("Efectivo que quedó", (closure.cashIncome - closure.cashExpenses).quetzales(), strong = true)
            Amount("Por transferencia", (closure.transferIncome - closure.transferExpenses).quetzales())
            Amount("Boletas entregadas", "${closure.ordersDelivered}")
        }
        closure.notes?.takeIf(String::isNotBlank)?.let { Note(it, icon = R.drawable.f_nota, color = Tone.Cielo, soft = Tone.Blanco) }
        WhatsAppButton("Mandar el resumen", null, { closureMessage(closure) }, Modifier.fillMaxWidth())
        if (access.can("daily_close.reopen")) {
            QuietButton("Volver a abrir este día", { opening = true }, Modifier.fillMaxWidth(), Tone.Ambar, R.drawable.f_candado_abierto)
        }
    }
    if (opening) {
        var reason by rememberSaveable { mutableStateOf("") }
        Sheet("¿Por qué se vuelve a abrir?", { opening = false }) {
            listOf("Faltó anotar un gasto", "Faltó anotar un cobro", "Se cerró por error").forEach {
                Choice(it, reason == it, { reason = it }, Modifier.fillMaxWidth())
            }
            BigButton("Volver a abrir", {
                opening = false
                notices.attempt {
                    container.api.post("daily-close/${closure.id}/reopen", jsonOf("reason" to reason))
                    core.sync.runOnce()
                    notices.say("El día quedó abierto. No olvidés cerrarlo otra vez.")
                }
            }, enabled = reason.isNotEmpty())
        }
    }
}

/** Los días que ya se cerraron, del más nuevo al más viejo. */
@Composable
fun ClosuresScreen() {
    val core = LocalCore.current
    val nav = LocalNav.current
    val closures = remember { core.till.closures() }.live(null).value
    Page("Cierres", { nav.back() }) {
        when {
            closures == null -> Loading()
            closures.isEmpty() -> Empty(R.drawable.f_candado, "Todavía no se ha cerrado ningún día", "Al terminar el día, abrí Caja y tocá «Cerrar el día».")
            else -> LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = Gutter, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                closures.groupBy { it.closeDate.take(7) }.forEach { (_, days) ->
                    val first = Days.parse(days.first().closeDate)
                    item(key = "mes-$first") {
                        SectionTitle("${first.monthName().capitalized()} ${first.year}", trailing = {
                            Text(days.sumOf { it.netTotal }.quetzales(), style = Type.Head, color = Tone.Verde)
                        })
                    }
                    items(days, key = { it.id }) { closure ->
                        Panel {
                            LinkRow(
                                R.drawable.f_candado, Days.parse(closure.closeDate).let { "${it.long().substringBefore(" de ")}" }.capitalized(),
                                { nav.open(CloseRoute(closure.closeDate)) },
                                "Entró ${(closure.ordersIncome + closure.suppliesIncome).quetzales()}, salió ${closure.expensesTotal.quetzales()}",
                                value = closure.netTotal.quetzales(),
                            )
                        }
                    }
                }
            }
        }
    }
}
