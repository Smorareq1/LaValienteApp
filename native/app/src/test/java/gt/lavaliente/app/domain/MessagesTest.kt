package gt.lavaliente.app.domain

import gt.lavaliente.app.data.db.Customer
import gt.lavaliente.app.data.db.Order
import gt.lavaliente.app.data.db.OrderCharge
import gt.lavaliente.app.data.db.OrderGarment
import gt.lavaliente.app.data.db.OrderPayment
import gt.lavaliente.app.data.db.Stage
import gt.lavaliente.app.data.db.Ticket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lo que le llega al cliente por WhatsApp tiene que ser cierto. */
class MessagesTest {
    /** 23 de diciembre de 2026, 9:30 de la mañana en Guatemala. */
    private val morning = 1_798_039_800_000L

    private fun ticket(stage: Stage = Stage.RECEIVED, paid: Long = 0, pieces: Int = 3) = Ticket(
        order = Order(
            id = "b1", version = 1, orderDate = "2026-12-23", dailyNumber = 4, bookletSerial = "10501", customerId = "c1", nit = null,
            weightLbs = 850, totalPieces = pieces, observations = null, status = stage.wire, subtotal = 4250, discountTotal = 0, total = 4250,
            receivedById = null, deliveredAt = morning.takeIf { stage == Stage.DELIVERED }, deliveredById = null, cancelledAt = null,
            cancelledById = null, cancelReason = null, createdAt = morning,
        ),
        customer = Customer("c1", 1, "Marta Julia Coc", "5555 1234", null, null, null, null, true, ""),
        garments = listOf(OrderGarment("g1", 1, "b1", "camisa", pieces, null, null)),
        charges = listOf(OrderCharge("s1", 1, "b1", "wash", null, "Lavado por peso", 850, 500, 4250)),
        discounts = emptyList(),
        payments = if (paid == 0L) emptyList() else listOf(OrderPayment("p1", 1, "b1", paid, "cash", true, null, null, morning)),
    )

    private fun receipt(ticket: Ticket) = receiptMessage(ticket) { "Camisa" }

    @Test
    fun `el comprobante dice que trajo y que se le hace, sin precios`() {
        assertEquals(
            """
            *Lavandería La Valiente*
            Boleta *10501*
            miércoles 23 de diciembre, 9:30 am
            Cliente: Marta Julia Coc

            3 Camisa
            Son 3 prendas.

            Lo que le vamos a hacer:
            Lavado por peso, 8.5 libras

            Le avisamos cuando esté lista.
            Guarde este mensaje para recoger su ropa. ¡Gracias!
            """.trimIndent(),
            receipt(ticket()),
        )
    }

    @Test
    fun `mientras la ropa esta en la tienda el comprobante no lleva ni un precio`() {
        for (stage in listOf(Stage.RECEIVED, Stage.WASHING)) {
            assertFalse(Regex("Q\\d").containsMatchIn(receipt(ticket(stage))))
        }
    }

    @Test
    fun `recibida sin servicios no los inventa, y dice lo que dejo`() {
        val bare = ticket().let { it.copy(order = it.order.copy(subtotal = 0, total = 0), charges = emptyList()) }
        assertFalse("Lo que le vamos a hacer" in receipt(bare))
        val advance = OrderPayment("p1", 1, "b1", 5000, "cash", true, null, null, morning)
        val text = receipt(bare.copy(payments = listOf(advance)))
        assertTrue("Dejó Q50 a cuenta." in text)
        assertFalse("pagado" in text)
    }

    @Test
    fun `al estar lista le dice que se le hizo y el total`() {
        assertEquals(
            """
            Hola Marta, le saluda Lavandería La Valiente.
            Su ropa ya está lista. Boleta *10501*.

            Lo que le hicimos:
            Lavado por peso, 8.5 libras

            *Total: Q42.50*
            ¡Le esperamos!
            """.trimIndent(),
            readyMessage(ticket(Stage.READY)),
        )
    }

    @Test
    fun `despues de entregada el comprobante si lleva los precios`() {
        assertTrue("Lavado por peso, 8.5 libras: Q42.50" in receipt(ticket(Stage.DELIVERED, paid = 4250)))
    }

    @Test
    fun `con una sola prenda se dice en singular`() {
        assertTrue("Es 1 prenda." in receipt(ticket(pieces = 1)))
    }

    @Test
    fun `con abono dice el saldo y ya pagada no cobra otra vez`() {
        assertTrue("Total Q42.50, ya dejó Q20. *Saldo: Q22.50*" in readyMessage(ticket(Stage.READY, paid = 2000)))
        assertTrue("*Ya está pagado.*" in readyMessage(ticket(Stage.READY, paid = 4250)))
        assertTrue("Le devolvemos Q7.50 al recoger" in readyMessage(ticket(Stage.READY, paid = 5000)))
        assertTrue("Dejó Q20 a cuenta." in receipt(ticket(paid = 2000)))
        assertTrue("*Ya está pagado.*" in receipt(ticket(paid = 4250)))
    }

    @Test
    fun `a quien ya se llevo la ropa no se le pide que la recoja`() {
        val text = receipt(ticket(Stage.DELIVERED, paid = 5000))
        assertTrue("Entregada el miércoles 23 de diciembre." in text)
        assertTrue("*Ya está pagado.*" in text)
        assertFalse("recoger" in text)
    }

    @Test
    fun `el cobro junta las boletas que debe`() {
        val one = ticket(Stage.DELIVERED, paid = 4000)
        val other = one.copy(order = one.order.copy(id = "b2", bookletSerial = "10480"))
        assertTrue("*Q2.50* de la boleta 10501." in debtMessage(listOf(one)))
        assertTrue("*Q5* de las boletas 10501, 10480." in debtMessage(listOf(one, other)))
    }
}
