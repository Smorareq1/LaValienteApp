package gt.lavaliente.app.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/**
 * El día del negocio, que es el de Guatemala y no el del teléfono.
 *
 * Desfase fijo de −6 horas, igual que en el servidor: el país no cambia de
 * horario, y así un teléfono con la zona mal puesta sigue anotando en el día
 * correcto.
 */
object Days {
    val GUATEMALA: ZoneOffset = ZoneOffset.ofHours(-6)

    fun today(now: Long = System.currentTimeMillis()): LocalDate = of(now)

    fun of(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atOffset(GUATEMALA).toLocalDate()

    fun timeOf(millis: Long): LocalTime = Instant.ofEpochMilli(millis).atOffset(GUATEMALA).toLocalTime()

    fun parse(iso: String): LocalDate = LocalDate.parse(iso.take(10))

    /** Comienzo del día en milisegundos; el final es el comienzo del siguiente. */
    fun startOf(day: LocalDate): Long = day.atStartOfDay().toInstant(GUATEMALA).toEpochMilli()

    /** Un `timestamptz` del servidor. Sin desfase se lee como UTC. */
    fun parseInstant(iso: String): Long = runCatching { OffsetDateTime.parse(iso).toInstant() }
        .getOrElse { LocalDateTime.parse(iso).toInstant(ZoneOffset.UTC) }
        .toEpochMilli()

    fun isoInstant(millis: Long): String = Instant.ofEpochMilli(millis).toString()

    fun between(from: LocalDate, to: LocalDate): Int = ChronoUnit.DAYS.between(from, to).toInt()
}

private val WEEKDAYS = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
private val MONTHS = listOf(
    "enero", "febrero", "marzo", "abril", "mayo", "junio",
    "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre",
)

fun LocalDate.weekday(): String = WEEKDAYS[dayOfWeek.value - 1]
fun LocalDate.monthName(): String = MONTHS[monthValue - 1]

/** `23 dic` */
fun LocalDate.short(): String = "$dayOfMonth ${monthName().take(3)}"

/** `martes 23 de diciembre` */
fun LocalDate.long(): String = "${weekday()} $dayOfMonth de ${monthName()}"

/** `hoy`, `ayer`, `martes` (la última semana), `23 dic`, `23 dic 2025`. */
fun LocalDate.friendly(today: LocalDate = Days.today()): String = when (val ago = Days.between(this, today)) {
    0 -> "hoy"
    1 -> "ayer"
    -1 -> "mañana"
    in 2..6 -> weekday()
    else -> if (year == today.year || ago < 180) short() else "${short()} $year"
}

/** Como se dice dentro de una frase: `hoy`, `ayer`, `el martes`, `el 23 de diciembre`. */
fun LocalDate.said(today: LocalDate = Days.today()): String = when (Days.between(this, today)) {
    0 -> "hoy"
    1 -> "ayer"
    -1 -> "mañana"
    in 2..6 -> "el ${weekday()}"
    else -> "el $dayOfMonth de ${monthName()}" + if (year == today.year) "" else " de $year"
}

/** De cuándo es algo: `de hoy`, `del martes`, `del 23 de diciembre`. */
fun LocalDate.since(today: LocalDate = Days.today()): String = "de ${said(today)}".replace("de el ", "del ")

/** `hace 5 días`, para la ropa que nadie ha venido a traer. */
fun daysAgo(days: Int): String = when {
    days <= 0 -> "hoy"
    days == 1 -> "ayer"
    else -> "hace $days días"
}

/** `3:45 pm` */
fun LocalTime.friendly(): String {
    val h = if (hour % 12 == 0) 12 else hour % 12
    return "$h:${minute.toString().padStart(2, '0')} ${if (hour < 12) "am" else "pm"}"
}

fun String.capitalized(): String = replaceFirstChar { it.uppercase() }
