package gt.lavaliente.app.domain

import gt.lavaliente.app.core.Cents
import gt.lavaliente.app.data.db.Expense
import gt.lavaliente.app.data.db.Method
import gt.lavaliente.app.data.db.OrderPayment
import gt.lavaliente.app.data.db.SupplySale

/** El día sumado, con las mismas reglas que `daily_close/totals.py`. */
data class DayTotals(
    val orders: Cents,
    val supplies: Cents,
    val expenses: Cents,
    val cashIn: Cents,
    val transferIn: Cents,
    val cashOut: Cents,
    val transferOut: Cents,
    /** Lo que ese día se quedó debiendo y sigue sin pagarse. */
    val pending: Cents,
) {
    val income: Cents get() = orders + supplies

    /** Lo que queda del día. Un gasto pendiente ya cuenta en contra. */
    val net: Cents get() = income - expenses

    /** Lo que debe haber en el cajón. Un gasto pendiente todavía no salió de ahí, y
     *  uno de otro día que se pagó hoy sí. */
    val drawer: Cents get() = cashIn - cashOut

    companion object {
        val ZERO = DayTotals(0, 0, 0, 0, 0, 0, 0, 0)

        fun of(payments: List<OrderPayment>, sales: List<SupplySale>, expenses: List<Expense>, day: String): DayTotals {
            val live = sales.filter { it.cancelledAt == null }
            val owed = expenses.filter { it.expenseDate == day }
            val paid = expenses.filter { it.drawerDay == day }
            val cash = Method.CASH.wire
            val transfer = Method.TRANSFER.wire
            return DayTotals(
                orders = payments.sumOf { it.amount },
                supplies = live.sumOf { it.total },
                expenses = owed.sumOf { it.amount },
                cashIn = payments.filter { it.method == cash }.sumOf { it.amount } + live.filter { it.method == cash }.sumOf { it.total },
                transferIn = payments.filter { it.method == transfer }.sumOf { it.amount } +
                    live.filter { it.method == transfer }.sumOf { it.total },
                cashOut = paid.filter { it.method == cash }.sumOf { it.amount },
                transferOut = paid.filter { it.method == transfer }.sumOf { it.amount },
                pending = owed.filterNot { it.isPaid }.sumOf { it.amount },
            )
        }
    }
}

/** Los billetes y monedas de Guatemala, de mayor a menor, en centavos. */
object Bills {
    val ALL: List<Cents> = listOf(20_000, 10_000, 5_000, 2_000, 1_000, 500, 100, 50, 25)

    /** Con cuánto podría pagar alguien que debe [owed]: exacto y lo que redondea
     *  hacia arriba. Son los botones del cobro, para no teclear. */
    fun suggestions(owed: Cents): List<Cents> {
        if (owed <= 0) return emptyList()
        val notes = listOf<Cents>(500, 1_000, 2_000, 5_000, 10_000, 20_000)
        val rounded = notes.map { (owed + it - 1) / it * it }
        return (listOf(owed) + rounded).distinct().sorted().filter { it - owed < 20_000 }.take(6)
    }

    /** El vuelto partido en billetes, para entregarlo sin hacer cuentas. */
    fun split(amount: Cents): List<Pair<Cents, Int>> {
        var left = amount
        return ALL.mapNotNull { bill ->
            val count = (left / bill).toInt()
            left -= bill * count
            if (count > 0) bill to count else null
        }
    }
}
