package gt.lavaliente.app.domain

import gt.lavaliente.app.data.db.Promotion
import gt.lavaliente.app.data.db.ServiceOption
import gt.lavaliente.app.data.db.ServicePrice
import gt.lavaliente.app.data.db.ServiceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Los mismos casos que `BACKEND/tests/unit/test_order_pricing.py`, con los mismos
 * números. Si uno de estos cambia aquí y allá no, al cliente se le dice un total y
 * se le cobra otro.
 */
class PricingTest {
    private val services = listOf(
        service("wash_by_weight", "Lavado por peso", "per_unit"),
        service("wash_tub", "Lavado por tina", "tiered"),
        service("dry", "Secado", "tiered"),
        service("hand_wash", "Lavado a mano", "tiered"),
        service("extra_softener", "Rins (suavizante)", "per_unit"),
        service("delivery", "Entrega a domicilio", "variable"),
    )
    private val options = listOf(
        option("wash_tub", "G", "Grande"), option("wash_tub", "E", "Mediano"),
        option("dry", "T40", "Secado 40 min"), option("dry", "T60", "Secado 60 min"),
        option("hand_wash", "N2", "Nivel 2", 1, 4), option("hand_wash", "N3", "Nivel 3", 5, 9),
    )
    private val prices = listOf(
        price("wash_by_weight", null, 250),
        price("wash_tub", "G", 3000), price("wash_tub", "E", 2500),
        price("dry", "T40", 2000), price("dry", "T60", 3000),
        price("hand_wash", "N2", 500), price("hand_wash", "N3", 1000),
        price("extra_softener", null, 1000),
    )
    private val promotions = listOf(
        promotion("domicilio_50", "50% en domicilio", "percentage", 5000, """["pickup", "delivery"]"""),
        promotion("edredon_q5", "Q5 en edredones", "fixed_amount", 500, null),
        promotion("edredon_jul2026", "Promo edredón julio 2026", "special_price", 3500, """["wash_tub", "dry"]""", "2026-07-15", "2026-07-30"),
    )

    private fun book(day: String = "2026-07-20", prices: List<ServicePrice> = this.prices, promotions: List<Promotion> = this.promotions) =
        PriceBook(services, options, prices, promotions, day)

    private fun price(vararg charges: ChargeDraft, discounts: List<DiscountDraft> = emptyList(), book: PriceBook = book(), weight: Long? = null, pieces: Int = 0) =
        priceTicket(charges.toList(), discounts, book, weight, pieces)

    private val worked = arrayOf(
        ChargeDraft("wash_by_weight", quantity = 1250), ChargeDraft("wash_tub", "G"), ChargeDraft("dry", "T60"),
        ChargeDraft("extra_softener"), ChargeDraft("delivery", amount = 1500),
    )

    @Test
    fun `el ejemplo del plan da lo mismo que a mano`() {
        val ticket = price(*worked, discounts = listOf(DiscountDraft.Promo("domicilio_50")), weight = 1250)
        assertEquals(listOf(3125L, 3000L, 3000L, 1000L, 1500L), ticket.charges.map { it.amount })
        assertEquals(11_625, ticket.subtotal)
        assertEquals(750, ticket.discountTotal)
        assertEquals(10_875, ticket.total)
        assertTrue(ticket.canSave)
    }

    @Test
    fun `dos promociones en la misma boleta`() {
        val ticket = price(*worked, discounts = listOf(DiscountDraft.Promo("domicilio_50"), DiscountDraft.Promo("edredon_jul2026")), weight = 1250)
        assertEquals(listOf(750L, 2500L), ticket.discounts.map { it.amount })
        assertEquals(8_375, ticket.total)
    }

    @Test
    fun `cada linea se redondea antes de sumar`() {
        val ticket = price(ChargeDraft("wash_by_weight", quantity = 1233), weight = 1233)
        assertEquals(3083, ticket.charges.single().amount)
        assertEquals(3083, ticket.subtotal)
    }

    @Test
    fun `la linea lleva el nombre de la opcion`() {
        assertEquals("Secado — Secado 60 min", price(ChargeDraft("dry", "T60")).charges.single().description)
    }

    @Test
    fun `sin precio vigente no sale gratis`() {
        val ticket = price(ChargeDraft("extra_softener"), book = book(prices = emptyList()))
        assertFalse(ticket.canSave)
        assertEquals(listOf("«Rins (suavizante)» no tiene precio para ese día."), ticket.blockers)
    }

    @Test
    fun `se cobra al precio del dia de la boleta`() {
        val changed = listOf(
            price("extra_softener", null, 1000).copy(validTo = "2026-07-19"),
            price("extra_softener", null, 1200).copy(id = "nuevo", validFrom = "2026-07-20"),
        )
        assertEquals(1000, price(ChargeDraft("extra_softener"), book = book("2026-07-19", changed)).total)
        assertEquals(1200, price(ChargeDraft("extra_softener"), book = book("2026-07-20", changed)).total)
    }

    @Test
    fun `lo que falta se dice y no deja guardar`() {
        assertEquals(listOf("Falta elegir cuál lavado por tina."), price(ChargeDraft("wash_tub")).blockers)
        assertEquals(listOf("Falta elegir cuál lavado por tina."), price(ChargeDraft("wash_tub", "T60")).blockers)
        assertEquals(listOf("Falta cuánto se cobra por entrega a domicilio."), price(ChargeDraft("delivery")).blockers)
        assertEquals(1, price(ChargeDraft("planchado")).blockers.size)
    }

    @Test
    fun `la ropa se puede recibir sin decir que se le hace`() {
        val bare = price(pieces = 5)
        assertTrue(bare.canSave)
        assertFalse(bare.hasServices)
        assertEquals(0, bare.total)
    }

    @Test
    fun `el descuento no puede pasar del total`() {
        val over = price(ChargeDraft("extra_softener"), discounts = listOf(DiscountDraft.Manual("De más", 1100)))
        assertFalse(over.canSave)
        assertEquals(0, over.total)
        val exact = price(ChargeDraft("extra_softener"), discounts = listOf(DiscountDraft.Manual("Cortesía", 1000)))
        assertTrue(exact.canSave)
        assertEquals(0, exact.total)
        assertNull(exact.discounts.single().promotion)
    }

    @Test
    fun `una promocion que no rebaja nada se avisa`() {
        assertFalse(price(ChargeDraft("wash_tub", "E"), discounts = listOf(DiscountDraft.Promo("edredon_jul2026"))).canSave)
        assertFalse(price(ChargeDraft("wash_tub", "G"), discounts = listOf(DiscountDraft.Promo("domicilio_50"))).canSave)
    }

    @Test
    fun `una promocion vencida o apagada se avisa`() {
        val july = listOf(DiscountDraft.Promo("edredon_jul2026"))
        val tubAndDry = arrayOf(ChargeDraft("wash_tub", "G"), ChargeDraft("dry", "T60"))
        assertTrue(price(*tubAndDry, discounts = july, book = book("2026-07-30")).canSave)
        assertFalse(price(*tubAndDry, discounts = july, book = book("2026-07-31")).canSave)
        val off = promotions.map { it.copy(isActive = false) }
        assertFalse(price(*tubAndDry, discounts = july, book = book(promotions = off)).canSave)
        assertFalse(price(*tubAndDry, discounts = listOf(DiscountDraft.Promo("no_existe"))).canSave)
    }

    @Test
    fun `la misma promocion dos veces cuenta una`() {
        val twice = listOf(DiscountDraft.Promo("edredon_q5"), DiscountDraft.Promo("edredon_q5"))
        assertEquals(500, price(ChargeDraft("wash_tub", "G"), discounts = twice).discountTotal)
    }

    @Test
    fun `lavar por peso pide el peso y que sea el que se cobra`() {
        assertFalse(price(ChargeDraft("wash_by_weight", quantity = 1000)).canSave)
        assertFalse(price(ChargeDraft("wash_by_weight", quantity = 1000), weight = 1200).canSave)
        assertTrue(price(ChargeDraft("wash_by_weight", quantity = 1200), weight = 1200).canSave)
        assertTrue(price(ChargeDraft("wash_tub", "G")).canSave)
    }

    @Test
    fun `un nivel de lavado a mano que no toca avisa sin detener`() {
        val off = price(ChargeDraft("hand_wash", "N2"), pieces = 7)
        assertEquals(listOf("Elegiste 1 a 4 piezas y anotaste 7."), off.warnings)
        assertTrue(off.canSave)
        assertTrue(price(ChargeDraft("hand_wash", "N3"), pieces = 7).warnings.isEmpty())
        val mixed = price(ChargeDraft("wash_tub", "G"), ChargeDraft("hand_wash", "N2"), pieces = 7)
        assertTrue("a mano va solo una parte", mixed.warnings.isEmpty())
        val levels = options.filter { it.serviceTypeId == "hand_wash" }
        assertEquals("N3", handWashLevel(levels, 5)?.code)
        assertNull(handWashLevel(levels, 40))
    }

    private fun service(code: String, name: String, mode: String) = ServiceType(code, 1, code, name, mode, null, true, 0)

    private fun option(service: String, code: String, name: String, low: Int? = null, high: Int? = null) =
        ServiceOption("$service/$code", 1, service, code, name, low, high, true, 0)

    private fun price(service: String, option: String?, amount: Long) =
        ServicePrice("$service/$option", 1, service, option?.let { "$service/$it" }, amount, "2026-01-01", null)

    private fun promotion(code: String, name: String, type: String, value: Long, codes: String?, from: String = "2026-01-01", to: String? = null) =
        Promotion(code, 1, code, name, null, type, value, codes, from, to, true)
}
