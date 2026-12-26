package gt.lavaliente.app.ui.screens

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidthIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import gt.lavaliente.app.R
import gt.lavaliente.app.core.Cents
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.capitalized
import gt.lavaliente.app.core.daysAgo
import gt.lavaliente.app.core.friendly
import gt.lavaliente.app.core.plural
import gt.lavaliente.app.core.quetzales
import gt.lavaliente.app.core.short
import gt.lavaliente.app.data.db.Method
import gt.lavaliente.app.data.db.Stage
import gt.lavaliente.app.data.db.Ticket
import gt.lavaliente.app.domain.Bills
import gt.lavaliente.app.domain.URGENT
import gt.lavaliente.app.ui.LocalCore
import gt.lavaliente.app.ui.LocalToday
import gt.lavaliente.app.ui.kit.BigButton
import gt.lavaliente.app.ui.kit.Choice
import gt.lavaliente.app.ui.kit.Glyph
import gt.lavaliente.app.ui.kit.Pad
import gt.lavaliente.app.ui.kit.PadText
import gt.lavaliente.app.ui.kit.Panel
import gt.lavaliente.app.ui.kit.Pill
import gt.lavaliente.app.ui.kit.QuietButton
import gt.lavaliente.app.ui.kit.Segments
import gt.lavaliente.app.ui.kit.Sheet
import gt.lavaliente.app.ui.kit.Tag
import gt.lavaliente.app.ui.theme.Tone
import gt.lavaliente.app.ui.theme.Type
import gt.lavaliente.app.ui.whatsapp
import java.time.LocalDate
import java.util.Locale

/** Cuántos días en el estante ya son demasiados. */
const val FORGOTTEN_DAYS = 15

fun Ticket.isUrgent(urgentId: String?): Boolean = urgentId != null && charges.any { it.serviceTypeId == urgentId }

/** Lo atrasado y lo urgente primero: es el orden en que se debería lavar. */
fun workOrder(urgentId: String?): Comparator<Ticket> =
    compareByDescending<Ticket> { it.isUrgent(urgentId) }.thenBy { it.order.orderDate }.thenBy { it.order.createdAt }

@Composable
fun urgentServiceId(): String? = LocalCore.current.catalog.data.value.services.firstOrNull { it.code == URGENT }?.id

@Composable
fun MoneyState(ticket: Ticket) {
    when {
        ticket.stage == Stage.CANCELLED -> Pill("Anulada", Tone.Rojo, Tone.RojoSoft)
        ticket.needsServices -> {
            Pill("Sin servicios", Tone.Cielo, Tone.CieloSoft)
            if (ticket.paid > 0) Pill("Dejó ${ticket.paid.quetzales()}", Tone.Verde, Tone.VerdeSoft)
        }
        ticket.balance > 0 -> Pill("Debe ${ticket.balance.quetzales()}", Tone.Ambar, Tone.AmbarSoft)
        ticket.balance < 0 && ticket.stage.isOpen -> Pill("Devolver ${(-ticket.balance).quetzales()}", Tone.Cielo, Tone.CieloSoft)
        else -> Pill("Pagada", Tone.Verde, Tone.VerdeSoft)
    }
}

fun whenReceived(ticket: Ticket, today: LocalDate): String {
    val age = ticket.age(today)
    return if (age <= 0) "hoy, ${Days.timeOf(ticket.order.createdAt).friendly()}" else daysAgo(age)
}

@Composable
fun TicketRow(
    ticket: Ticket,
    today: LocalDate,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = ticket.name,
    detail: String? = null,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
) {
    Panel(modifier) {
        Column(Modifier.clickable(role = Role.Button, onClick = onClick).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tag(ticket)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = Type.Head, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        detail ?: listOfNotNull(
                            plural(ticket.pieces, "prenda").takeIf { ticket.pieces > 0 },
                            whenReceived(ticket, today),
                        ).joinToString(", ").capitalized(),
                        style = Type.Small, color = Tone.Gris,
                    )
                    FlowRow(
                        Modifier.padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MoneyState(ticket)
                        if (ticket.stage.isOpen && ticket.isUrgent(urgentServiceId())) {
                            Pill("Urgente", Tone.Rojo, Tone.RojoSoft, icon = R.drawable.ic_bolt)
                        }
                    }
                }
            }
            if (footer != null) Column(Modifier.padding(top = 10.dp), content = footer)
        }
    }
}

/** Efectivo o transferencia. Con transferencia se puede guardar el número. */
@Composable
fun MethodPicker(method: Method, onMethod: (Method) -> Unit, modifier: Modifier = Modifier) {
    // En un teléfono angosto, o con la letra grande, el dibujo partía «Transferencia» en dos.
    val roomy = LocalConfiguration.current.let { it.screenWidthDp / it.fontScale } >= 380
    Segments(
        Method.entries, method, { it.label }, onMethod, modifier,
        icon = if (roomy) ({ if (it == Method.CASH) R.drawable.f_billete else R.drawable.f_banco }) else null,
    )
}

/** Una cantidad de dinero tecleada en grande. */
@Composable
fun MoneySheet(title: String, onClose: () -> Unit, button: String, initial: Cents = 0, max: Cents? = null, maxMessage: String? = null, onDone: (Cents) -> Unit) {
    var text by rememberSaveable { mutableStateOf(PadText.of(initial)) }
    val value = PadText.value(text)
    val tooMuch = max != null && value > max
    Sheet(title, onClose) {
        Text(if (text.isEmpty()) "Q0" else "Q$text", style = Type.Huge, color = if (tooMuch) Tone.Rojo else if (text.isEmpty()) Tone.Gris else Tone.Tinta)
        if (tooMuch && maxMessage != null) Text(maxMessage, style = Type.Small, color = Tone.Rojo)
        Pad(text, { text = it })
        BigButton(button, { onDone(value); onClose() }, enabled = value > 0 && !tooMuch)
    }
}

/**
 * Con cuánto paga y cuánto hay que darle. Los botones son los billetes con los
 * que alguien pagaría esa cuenta, así que casi nunca hay que teclear.
 */
@Composable
fun ChangeHelper(owed: Cents, given: Cents?, onGiven: (Cents?) -> Unit, modifier: Modifier = Modifier) {
    var typing by rememberSaveable { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("¿Con cuánto paga?", style = Type.Strong)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 3) {
            val options = Bills.suggestions(owed)
            options.take(5).forEach { amount ->
                Choice(if (amount == owed) "Exacto" else amount.quetzales(), given == amount, { onGiven(amount) }, Modifier.weight(1f))
            }
            Choice(
                if (given != null && given !in options) given.quetzales() else "Otro",
                given != null && given !in options, { typing = true }, Modifier.weight(1f),
            )
        }
        val change = (given ?: 0) - owed
        if (given != null && change > 0) {
            Panel(Modifier, androidx.compose.foundation.layout.PaddingValues(16.dp), Tone.MagentaSoft) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Dale de vuelto", style = Type.Strong)
                        Text(
                            Bills.split(change).joinToString(" y ") { (bill, count) -> if (count == 1) "uno de ${bill.quetzales()}" else "$count de ${bill.quetzales()}" }
                                .capitalized(),
                            style = Type.Small,
                        )
                    }
                    Text(change.quetzales(), style = Type.Big, color = Tone.Magenta)
                }
            }
        }
    }
    if (typing) MoneySheet("¿Con cuánto paga?", { typing = false }, "Usar esta cantidad") { onGiven(it.coerceAtLeast(owed)) }
}

/** Elegir un día sin abrir un calendario casi nunca. */
@Composable
fun DayPicker(day: LocalDate, onDay: (LocalDate) -> Unit, modifier: Modifier = Modifier, future: Boolean = false) {
    var calendar by rememberSaveable { mutableStateOf(false) }
    val today = LocalToday.current
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Choice("Hoy", day == today, { onDay(today) }, Modifier.weight(1f))
        Choice("Ayer", day == today.minusDays(1), { onDay(today.minusDays(1)) }, Modifier.weight(1f))
        val other = day != today && day != today.minusDays(1)
        Choice(if (other) day.short() else "Otro", other, { calendar = true }, Modifier.weight(1f), R.drawable.f_calendario)
    }
    if (calendar) CalendarSheet(day, { calendar = false }, future, onDay)
}

@Composable
fun CalendarSheet(day: LocalDate, onClose: () -> Unit, future: Boolean = false, onDay: (LocalDate) -> Unit) {
    val today = LocalToday.current
    // El calendario habla como el resto de la app, esté como esté el teléfono.
    val phone = LocalConfiguration.current
    val spanish = remember(phone) { Configuration(phone).apply { setLocale(Locale.forLanguageTag("es-GT")) } }
    CompositionLocalProvider(LocalConfiguration provides spanish) {
        val state = androidx.compose.material3.rememberDatePickerState(
            initialSelectedDateMillis = day.toEpochDay() * 86_400_000L,
            selectableDates = object : androidx.compose.material3.SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = future || utcTimeMillis / 86_400_000L <= today.toEpochDay()
            },
        )
        Sheet("Elegí el día", onClose) {
            // Pide 360 de ancho: en un teléfono angosto se sale del margen en vez de cortar el sábado.
            androidx.compose.material3.DatePicker(
                state, Modifier.requiredWidthIn(min = 360.dp), title = null, headline = null, showModeToggle = false,
                colors = androidx.compose.material3.DatePickerDefaults.colors(containerColor = Tone.Blanco),
            )
            BigButton("Usar este día", {
                state.selectedDateMillis?.let { onDay(LocalDate.ofEpochDay(it / 86_400_000L)) }
                onClose()
            })
        }
    }
}

/** El botón verde que abre la conversación con el mensaje listo. */
@Composable
fun WhatsAppButton(text: String, phone: String?, message: () -> String, modifier: Modifier = Modifier, onSent: () -> Unit = {}) {
    val context = LocalContext.current
    QuietButton(
        text,
        {
            context.whatsapp(phone, message())
            onSent()
        },
        modifier, color = Tone.Verde, icon = R.drawable.f_chat,
    )
}

@Composable
fun BackLink(text: String, onClick: () -> Unit, color: androidx.compose.ui.graphics.Color = Tone.Magenta) {
    Row(
        Modifier.clickable(role = Role.Button, onClick = onClick).padding(vertical = 14.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = Type.Strong, color = color)
        Glyph(R.drawable.ic_chevron_right, color, 24.dp)
    }
}
