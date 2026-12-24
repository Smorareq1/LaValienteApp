package gt.lavaliente.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import gt.lavaliente.app.R
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.capitalized
import gt.lavaliente.app.core.firstName
import gt.lavaliente.app.core.friendly
import gt.lavaliente.app.core.long
import gt.lavaliente.app.core.quetzales
import gt.lavaliente.app.data.db.Attendance
import gt.lavaliente.app.data.db.Employee
import gt.lavaliente.app.data.db.Method
import gt.lavaliente.app.domain.clock
import gt.lavaliente.app.domain.hoursLabel
import gt.lavaliente.app.domain.overtimePay
import gt.lavaliente.app.domain.rateOn
import gt.lavaliente.app.domain.shiftFor
import gt.lavaliente.app.domain.suggestedOvertime
import gt.lavaliente.app.ui.LocalAccess
import gt.lavaliente.app.ui.LocalCore
import gt.lavaliente.app.ui.LocalNav
import gt.lavaliente.app.ui.LocalToday
import gt.lavaliente.app.ui.kit.Amount
import gt.lavaliente.app.ui.kit.BigButton
import gt.lavaliente.app.ui.kit.Choice
import gt.lavaliente.app.ui.kit.Empty
import gt.lavaliente.app.ui.kit.Gutter
import gt.lavaliente.app.ui.kit.IconAction
import gt.lavaliente.app.ui.kit.Loading
import gt.lavaliente.app.ui.kit.LocalNotices
import gt.lavaliente.app.ui.kit.Page
import gt.lavaliente.app.ui.kit.Panel
import gt.lavaliente.app.ui.kit.Pill
import gt.lavaliente.app.ui.kit.QuietButton
import gt.lavaliente.app.ui.kit.SectionTitle
import gt.lavaliente.app.ui.kit.Sheet
import gt.lavaliente.app.ui.kit.Stepper
import gt.lavaliente.app.ui.live
import gt.lavaliente.app.ui.theme.Tone
import gt.lavaliente.app.ui.theme.Type
import java.time.LocalTime
import java.time.temporal.ChronoUnit

private fun now(): LocalTime = Days.timeOf(System.currentTimeMillis()).truncatedTo(ChronoUnit.MINUTES)

/** Quién vino hoy. Un toque al llegar y otro al irse. */
@Composable
fun StaffScreen() {
    val core = LocalCore.current
    val nav = LocalNav.current
    val access = LocalAccess.current
    val notices = LocalNotices.current
    val today = LocalToday.current
    val employees by core.staff.employees.live(core.staff.employees.value)
    val shifts by core.staff.shifts.live(core.staff.shifts.value)
    val rates by core.staff.rates.live(core.staff.rates.value)
    val records by remember(today) { core.staff.on(today.toString()) }.live(null)
    val before by remember(today) { core.staff.between(today.minusDays(14).toString(), today.minusDays(1).toString()) }.live(emptyList())
    val paid by remember(today) { core.staff.overtimePaid(today.minusDays(60).toString(), today.toString()) }.live(emptyList())
    var leaving by remember { mutableStateOf<Attendance?>(null) }
    var fixing by remember { mutableStateOf<Attendance?>(null) }
    var paying by remember { mutableStateOf<Attendance?>(null) }
    val records14 = access.can("attendance.record")

    fun employee(record: Attendance): Employee? = employees.firstOrNull { it.id == record.employeeId }
    fun leave(record: Attendance, minutes: Int, at: LocalTime) {
        val person = employee(record) ?: return
        notices.attempt {
            val done = core.staff.leave(record, person, at, minutes)
            notices.done("${firstName(person.fullName)} salió a las ${at.friendly()}.", done.undo)
        }
    }

    Page(
        "Personal", { nav.back() },
        trailing = { if (access.can("staff.manage")) IconAction(R.drawable.f_ajustes, "Empleados, turnos y pago") { nav.open(StaffAdminRoute) } },
    ) {
        val active = employees.filter { it.isActive }
        if (active.isEmpty()) {
            Empty(R.drawable.f_personal, "Todavía no hay empleados", "Agregalos para anotar a qué hora llegan y se van.") {
                if (access.can("staff.manage")) QuietButton("Agregar empleados", { nav.open(StaffAdminRoute) })
            }
            return@Page
        }
        val here = records ?: return@Page Loading()
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = Gutter, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text(today.long().capitalized(), style = Type.Head, color = Tone.Gris) }
            items(active, key = { it.id }) { person ->
                val record = here.firstOrNull { it.employeeId == person.id }
                Panel(padding = PaddingValues(16.dp)) {
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = record != null && records14, role = Role.Button, onClickLabel = "Corregir las horas") { fixing = record },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(person.fullName, style = Type.Head)
                            Text(record?.let(::hours) ?: "No ha llegado", style = Type.Body, color = Tone.Gris)
                        }
                        when {
                            record == null -> Unit
                            record.clockOut == null -> Pill("Trabajando", Tone.Verde, Tone.VerdeSoft)
                            else -> Pill("Ya salió", Tone.Gris, Tone.GrisSoft)
                        }
                    }
                    val owes = record != null && record.overtimeMinutes > 0 && access.can("expenses.create") && paid.none { it.attendanceRecordId == record.id }
                    if (records14 && (record?.clockOut == null || owes)) Column(Modifier.padding(top = 12.dp)) {
                        when {
                            record == null -> QuietButton("Llegó", {
                                val at = now()
                                notices.attempt {
                                    val done = core.staff.arrive(person, shiftFor(shifts, at), at)
                                    notices.done("${firstName(person.fullName)} llegó a las ${at.friendly()}.", done.undo)
                                }
                            }, Modifier.fillMaxWidth(), Tone.Magenta)
                            record.clockOut == null -> QuietButton("Se va", {
                                val at = now()
                                if (at <= clock(record.clockIn)) {
                                    // Entrada y salida en el mismo minuto no es una jornada: fue un toque de más.
                                    notices.fail("${firstName(person.fullName)} acaba de entrar. Si la hora está mal, tocá su nombre para corregirla.")
                                    return@QuietButton
                                }
                                val extra = suggestedOvertime(clock(record.clockIn), at, shifts.firstOrNull { it.id == record.shiftId })
                                if (extra >= 10) leaving = record else leave(record, 0, at)
                            }, Modifier.fillMaxWidth())
                            owes -> QuietButton(
                                "Pagar ${hoursLabel(record.overtimeMinutes)} extra", { paying = record }, Modifier.fillMaxWidth(), Tone.Verde, R.drawable.f_billete,
                            )
                        }
                    }
                }
            }
            if (before.isNotEmpty()) {
                item { SectionTitle("Días anteriores") }
                items(before, key = { it.id }) { record ->
                    val person = employee(record) ?: return@items
                    val owes = record.overtimeMinutes > 0 && paid.none { it.attendanceRecordId == record.id }
                    Panel(padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                        Row(Modifier.clickable(enabled = records14, role = Role.Button) { fixing = record }, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(person.fullName, style = Type.Strong)
                                Text("${Days.parse(record.workDate).friendly(today).capitalized()}, ${hours(record).lowercase()}", style = Type.Small, color = Tone.Gris)
                            }
                            if (record.clockOut == null) Pill("Falta la salida", Tone.Ambar, Tone.AmbarSoft)
                            if (record.overtimeMinutes > 0 && !owes) Pill("Extra pagada", Tone.Verde, Tone.VerdeSoft)
                        }
                        if (owes && access.can("expenses.create")) {
                            QuietButton("Pagar ${hoursLabel(record.overtimeMinutes)} extra", { paying = record }, Modifier.fillMaxWidth().padding(top = 8.dp), Tone.Verde, R.drawable.f_billete)
                        }
                    }
                }
            }
        }
    }

    leaving?.let { record ->
        val at = remember(record) { now() }
        val extra = suggestedOvertime(clock(record.clockIn), at, shifts.firstOrNull { it.id == record.shiftId })
        val rate = rateOn(rates, record.workDate)
        Sheet("Se quedó ${hoursLabel(extra)} más", { leaving = null }) {
            Text("¿Se le cuentan como horas extra?", style = Type.Body, color = Tone.Gris)
            val rounded = extra / 30 * 30
            listOf(extra, rounded).filter { it > 0 }.distinct().forEach { minutes ->
                BigButton(
                    "Contar ${hoursLabel(minutes)}" + (rate?.let { ", son ${overtimePay(minutes, it).quetzales()}" } ?: ""),
                    { leaving = null; leave(record, minutes, at) },
                )
            }
            QuietButton("No, solo anotar la salida", { leaving = null; leave(record, 0, at) }, Modifier.fillMaxWidth())
        }
    }
    fixing?.let { record -> employee(record)?.let { FixSheet(record, it) { fixing = null } } }
    paying?.let { record ->
        val person = employee(record) ?: return@let
        PayOvertimeSheet(record, person, rateOn(rates, record.workDate)) { paying = null }
    }
}

private fun hours(record: Attendance): String {
    val start = "Entró a las ${clock(record.clockIn).friendly()}"
    val end = record.clockOut?.let { ", salió a las ${clock(it).friendly()}" } ?: ""
    return start + end + if (record.overtimeMinutes > 0) ", ${hoursLabel(record.overtimeMinutes)} extra" else ""
}

@Composable
private fun FixSheet(record: Attendance, person: Employee, onClose: () -> Unit) {
    val core = LocalCore.current
    val notices = LocalNotices.current
    val shifts by core.staff.shifts.live(core.staff.shifts.value)
    var clockIn by remember { mutableStateOf(clock(record.clockIn)) }
    var clockOut by remember { mutableStateOf(record.clockOut?.let(::clock)) }
    var shiftId by remember { mutableStateOf(record.shiftId) }
    var extra by remember { mutableStateOf(record.overtimeMinutes) }
    var picking by remember { mutableStateOf(0) }
    val wrong = clockOut?.let { it <= clockIn } == true
    if (picking > 0) {
        TimeSheet(if (picking == 1) "¿A qué hora entró?" else "¿A qué hora salió?", if (picking == 1) clockIn else clockOut ?: now(), { picking = 0 }) {
            if (picking == 1) clockIn = it else clockOut = it
        }
        return
    }
    Sheet(person.fullName, onClose) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuietButton("Entró\n${clockIn.friendly()}", { picking = 1 }, Modifier.weight(1f), Tone.Tinta)
            QuietButton("Salió\n${clockOut?.friendly() ?: if (record.workDate == LocalToday.current.toString()) "todavía no" else "sin anotar"}", { picking = 2 }, Modifier.weight(1f), Tone.Tinta)
        }
        if (wrong) Text("La salida tiene que ser después de la entrada.", style = Type.Small, color = Tone.Rojo)
        val active = shifts.filter { it.isActive || it.id == shiftId }
        if (active.isNotEmpty()) {
            Text("Turno", style = Type.Strong)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                active.take(3).forEach { shift -> Choice(shift.name, shift.id == shiftId, { shiftId = shift.id }, Modifier.weight(1f), minHeight = 52.dp) }
            }
        }
        if (clockOut != null) {
            val stayed = if (wrong) 0 else suggestedOvertime(clockIn, clockOut, shifts.firstOrNull { it.id == shiftId })
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Horas extra", style = Type.Strong)
                    if (stayed >= 10) Text("Trabajó ${hoursLabel(stayed)} más que su turno", style = Type.Small, color = Tone.Gris)
                }
                Stepper(extra / 15, { extra = it * 15 }, max = 48, text = if (extra == 0) "0" else hoursLabel(extra))
            }
        }
        BigButton("Guardar", {
            onClose()
            notices.attempt {
                val done = core.staff.fix(record, person, clockIn, clockOut, shifts.firstOrNull { it.id == shiftId }, if (clockOut == null) 0 else extra)
                notices.done("Horas de ${firstName(person.fullName)} corregidas.", done.undo)
            }
        }, enabled = !wrong)
    }
}

@Composable
fun TimeSheet(title: String, initial: LocalTime, onClose: () -> Unit, onTime: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour = false)
    Sheet(title, onClose) {
        TimePicker(state, Modifier.align(Alignment.CenterHorizontally))
        BigButton("Usar esta hora", { onTime(LocalTime.of(state.hour, state.minute)); onClose() })
    }
}

@Composable
private fun PayOvertimeSheet(record: Attendance, person: Employee, rate: Long?, onClose: () -> Unit) {
    val core = LocalCore.current
    val nav = LocalNav.current
    val access = LocalAccess.current
    val notices = LocalNotices.current
    var method by rememberSaveable { mutableStateOf(Method.CASH) }
    Sheet("Horas extra de ${firstName(person.fullName)}", onClose) {
        if (rate == null) {
            Text("Falta decir a cuánto se paga la hora extra.", style = Type.Body)
            if (access.can("staff.manage")) BigButton("Poner el precio de la hora", { onClose(); nav.open(StaffAdminRoute) })
            return@Sheet
        }
        val amount = overtimePay(record.overtimeMinutes, rate)
        Amount(hoursLabel(record.overtimeMinutes) + " a ${rate.quetzales()} la hora", amount.quetzales(), strong = true)
        MethodPicker(method, { method = it })
        BigButton("Pagar ${amount.quetzales()}", {
            onClose()
            notices.attempt {
                val done = core.staff.payOvertime(record, person, amount, method)
                notices.done("Pagaste ${amount.quetzales()} de horas extra. Quedó como gasto de hoy.", done.undo)
            }
        }, icon = R.drawable.ic_payments)
    }
}
