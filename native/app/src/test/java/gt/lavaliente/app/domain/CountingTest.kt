package gt.lavaliente.app.domain

import gt.lavaliente.app.data.db.Expense
import gt.lavaliente.app.data.db.OrderPayment
import gt.lavaliente.app.data.db.PayrollRate
import gt.lavaliente.app.data.db.Product
import gt.lavaliente.app.data.db.ProductLot
import gt.lavaliente.app.data.db.SupplySale
import gt.lavaliente.app.data.db.SupplySaleItem
import gt.lavaliente.app.data.db.WorkShift
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class BillsTest {
    @Test
    fun `sugiere con que podrian pagar`() {
        assertEquals(listOf(5500L, 6000L, 10_000L, 20_000L), Bills.suggestions(5500))
        assertEquals(listOf(10_000L, 20_000L), Bills.suggestions(10_000))
        assertTrue(Bills.suggestions(0).isEmpty())
        assertTrue(Bills.suggestions(-100).isEmpty())
    }

    @Test
    fun `siempre cubre lo que se debe`() {
        for (owed in 25L..60_000L step 25) {
            val options = Bills.suggestions(owed)
            assertEquals("Q$owed", owed, options.first())
            assertTrue(options.all { it >= owed } && options == options.sorted().distinct() && options.size <= 6)
        }
    }

    @Test
    fun `parte el vuelto en billetes`() {
        assertEquals(listOf(2000L to 2, 500L to 1), Bills.split(4500))
        assertEquals(listOf(100L to 3, 50L to 1, 25L to 1), Bills.split(375))
        for (amount in 0L..50_000L step 25) assertEquals(amount, Bills.split(amount).sumOf { (bill, n) -> bill * n })
    }
}

class DayTotalsTest {
    private fun payment(amount: Long, method: String) = OrderPayment("p$amount", 1, "o", amount, method, false, null, null, 0)
    private fun sale(total: Long, method: String, cancelled: Boolean = false) =
        SupplySale("s$total", 1, "2026-12-23", null, null, method, null, total, null, if (cancelled) 1 else null, null, null, 0)

    private val today = "2026-12-23"

    private fun expense(amount: Long, method: String, status: String, day: String = today, paidOn: String? = null) =
        Expense("e$amount", 1, day, "c", "x", amount, method, status, paidOn, null, null, null, null, null, null)

    @Test
    fun `un gasto del sabado pagado hoy sale de la caja de hoy y le cuesta al sabado`() {
        val late = expense(18000, "cash", "paid", day = "2026-12-19", paidOn = today)
        val now = DayTotals.of(listOf(payment(20000, "cash")), emptyList(), listOf(late), today)
        assertEquals(0, now.expenses)
        assertEquals(2000, now.drawer)
        val saturday = DayTotals.of(emptyList(), emptyList(), listOf(late), "2026-12-19")
        assertEquals(18000, saturday.expenses)
        assertEquals(0, saturday.drawer)
        assertEquals(0, saturday.pending)
    }

    @Test
    fun `el cajon solo cuenta efectivo que ya se movio`() {
        val day = DayTotals.of(
            payments = listOf(payment(5000, "cash"), payment(3000, "transfer")),
            sales = listOf(sale(1000, "cash"), sale(9900, "cash", cancelled = true)),
            expenses = listOf(expense(700, "cash", "paid"), expense(400, "cash", "pending"), expense(200, "transfer", "paid")),
            day = today,
        )
        assertEquals(8000, day.orders)
        assertEquals(1000, day.supplies)
        assertEquals(9000, day.income)
        assertEquals(1300, day.expenses)
        assertEquals(7700, day.net)
        assertEquals(5300, day.drawer)
        assertEquals(400, day.pending)
    }
}

class OvertimeTest {
    private val day = WorkShift("d", 1, "day", "Día", "07:00:00", "13:00:00", true, 0)
    private val late = WorkShift("t", 1, "late", "Tarde", "13:00:00", "19:00:00", true, 1)
    private fun at(text: String) = LocalTime.parse(text)

    @Test
    fun `lo extra es lo que pasa de la duracion del turno`() {
        assertEquals(0, suggestedOvertime(at("07:20"), at("13:20"), day))
        assertEquals(50, suggestedOvertime(at("07:00"), at("13:50"), day))
        assertEquals(0, suggestedOvertime(at("07:00"), at("11:00"), day))
        assertEquals(0, suggestedOvertime(at("07:00"), null, day))
        assertEquals(0, suggestedOvertime(at("07:00"), at("18:00"), null))
    }

    @Test
    fun `se paga por minuto y se redondea al centavo`() {
        assertEquals(1000, overtimePay(60, 1000))
        assertEquals(167, overtimePay(10, 1000))
        assertEquals(0, overtimePay(0, 1000))
    }

    @Test
    fun `el turno que toca a cada hora`() {
        val shifts = listOf(day, late)
        assertEquals("d", shiftFor(shifts, at("06:20"))?.id)
        assertEquals("d", shiftFor(shifts, at("12:20"))?.id)
        assertEquals("t", shiftFor(shifts, at("13:05"))?.id)
        assertEquals("t", shiftFor(shifts, at("20:00"))?.id)
        assertNull(shiftFor(listOf(day.copy(isActive = false)), at("08:00")))
    }

    @Test
    fun `la tarifa es la de ese dia`() {
        val rates = listOf(
            PayrollRate("1", 1, OVERTIME_RATE, 1000, "2026-01-01", "2026-06-30"),
            PayrollRate("2", 1, OVERTIME_RATE, 1250, "2026-07-01", null),
        )
        assertEquals(1000L, rateOn(rates, "2026-06-30"))
        assertEquals(1250L, rateOn(rates, "2026-07-01"))
        assertNull(rateOn(rates, "2025-12-31"))
    }

    @Test
    fun `la hora viaja con segundos`() {
        assertEquals("07:05:00", at("07:05:31.5").wire())
    }
}

class ShelfTest {
    private val soap = Product("soap", 1, "Detergente", "bolsa", null, null, true, 0)
    private fun lot(id: String, number: Int, available: Long, price: Long?, received: String = "2026-12-0$number") =
        ProductLot(id, 1, "soap", number, 10_00, available, price, received)

    private fun shelf(vararg lots: ProductLot, unsynced: List<SupplySaleItem> = emptyList()) =
        ShelfItem.of(listOf(soap), lots.toList(), unsynced).single()

    @Test
    fun `sale primero el lote mas viejo`() {
        val item = shelf(lot("b", 2, 500, 1200), lot("a", 1, 200, 1000))
        assertEquals(1000L, item.price)
        assertEquals(listOf("a" to 200L, "b" to 100L), item.take(300).map { it.lot.id to it.quantity })
        assertEquals(3200, item.cost(300))
    }

    @Test
    fun `lo que no alcanza se cobra al precio del ultimo`() {
        val item = shelf(lot("a", 1, 100, 1000))
        assertEquals(2000, item.cost(200))
        assertEquals(1000L, shelf(lot("a", 1, 0, 1000)).price)
    }

    @Test
    fun `lo de uso interno no se vende`() {
        val item = shelf(lot("a", 1, 500, null))
        assertNull(item.price)
        assertEquals(500, item.available)
        assertEquals(0, item.forSale)
        assertTrue(item.take(100).isEmpty())
    }

    @Test
    fun `descuenta lo que este telefono ya vendio`() {
        val sold = SupplySaleItem("i", 0, "s", "a", "Detergente", 150, 1000, 1500)
        assertEquals(50, shelf(lot("a", 1, 200, 1000), unsynced = listOf(sold)).available)
    }
}
