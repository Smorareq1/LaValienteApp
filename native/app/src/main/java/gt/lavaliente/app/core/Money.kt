package gt.lavaliente.app.core

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Dinero y cantidades como centésimas enteras: centavos, o centésimas de libra.
 *
 * Nunca `Double`. Un quetzal con cincuenta es `150`, y el redondeo de una línea
 * (precio × cantidad) es el mismo "medio hacia arriba" que usa el servidor.
 */
typealias Cents = Long

const val ONE: Long = 100

object Fixed2 {
    /** `"75.00"`, `"75"`, `"2.5"` → centésimas. `null` si no es un número. */
    fun parse(text: String?): Long? {
        val clean = text?.trim()?.replace(",", "") ?: return null
        val value = clean.toBigDecimalOrNull() ?: return null
        return value.setScale(2, RoundingMode.HALF_UP).unscaledValue().toLong()
    }

    /** Como viaja al servidor: siempre dos decimales, punto, sin separador. */
    fun wire(value: Long): String = BigDecimal.valueOf(value, 2).toPlainString()

    /** `unit × quantity`, las dos en centésimas, redondeado medio hacia arriba. */
    fun multiply(unit: Long, quantity: Long): Long = divideHalfUp(unit * quantity, 100)

    fun divideHalfUp(dividend: Long, divisor: Long): Long =
        BigDecimal.valueOf(dividend).divide(BigDecimal.valueOf(divisor), 0, RoundingMode.HALF_UP).toLong()
}

private fun grouped(units: Long): String = units.toString().reversed().chunked(3).joinToString(",").reversed()

/** `Q75`, `Q12.50`, `Q1,250`, `-Q20`. Los centavos solo aparecen cuando los hay. */
fun Cents.quetzales(): String {
    val sign = if (this < 0) "-" else ""
    val value = kotlin.math.abs(this)
    val cents = value % 100
    return sign + "Q" + grouped(value / 100) + if (cents == 0L) "" else "." + cents.toString().padStart(2, '0')
}

/** `3`, `12.5`: una cantidad sin ceros de adorno. */
fun Long.quantity(): String = BigDecimal.valueOf(this, 2).stripTrailingZeros().toPlainString()

/** `1 prenda`, `4 prendas`. */
fun plural(count: Int, one: String, many: String = one + "s"): String = "$count " + if (count == 1) one else many
