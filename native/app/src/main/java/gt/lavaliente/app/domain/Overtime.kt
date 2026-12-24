package gt.lavaliente.app.domain

import gt.lavaliente.app.core.Cents
import gt.lavaliente.app.core.Fixed2
import gt.lavaliente.app.data.db.PayrollRate
import gt.lavaliente.app.data.db.WorkShift
import java.time.LocalTime
import java.time.temporal.ChronoUnit

const val OVERTIME_RATE = "overtime_hour"
const val OVERTIME_CATEGORY = "Horas extra"

fun clock(text: String): LocalTime = LocalTime.parse(text)

/** Como la espera el servidor: `07:05:00`. */
fun LocalTime.wire(): String = truncatedTo(ChronoUnit.MINUTES).toString().let { if (it.length == 5) "$it:00" else it }

fun minutesBetween(from: LocalTime, to: LocalTime): Int = ChronoUnit.MINUTES.between(from, to).toInt()

/** Lo trabajado de más contra lo que dura el turno, llegue uno a la hora que llegue. */
fun suggestedOvertime(clockIn: LocalTime, clockOut: LocalTime?, shift: WorkShift?): Int {
    if (clockOut == null || shift == null) return 0
    val scheduled = minutesBetween(clock(shift.startsAt), clock(shift.endsAt))
    return (minutesBetween(clockIn, clockOut) - scheduled).coerceAtLeast(0)
}

fun overtimePay(minutes: Int, hourlyRate: Cents): Cents =
    if (minutes <= 0) 0 else Fixed2.divideHalfUp(minutes * hourlyRate, 60)

fun rateOn(rates: List<PayrollRate>, day: String): Cents? = rates.filter {
    it.code == OVERTIME_RATE && it.validFrom <= day && (it.validTo == null || day <= it.validTo)
}.maxByOrNull { it.validFrom }?.amount

/** El turno que toca a esta hora: el que está corriendo o el que empieza más cerca. */
fun shiftFor(shifts: List<WorkShift>, now: LocalTime): WorkShift? {
    val active = shifts.filter { it.isActive }
    return active.firstOrNull { now >= clock(it.startsAt).minusMinutes(45) && now < clock(it.endsAt) }
        ?: active.minByOrNull { kotlin.math.abs(minutesBetween(clock(it.startsAt), now)) }
}

fun hoursLabel(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} min"
}
