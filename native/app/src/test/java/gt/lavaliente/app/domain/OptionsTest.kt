package gt.lavaliente.app.domain

import gt.lavaliente.app.data.db.ServiceOption
import gt.lavaliente.app.data.db.ServicePrice
import gt.lavaliente.app.data.db.ServiceType
import gt.lavaliente.app.data.db.chargeLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Mover los rangos no puede dejar un número de piezas sin precio, ni con dos. */
class OptionsTest {
    private val byHand = ServiceType("h", 1, "hand_wash", "Lavado a mano", "tiered", "nivel", true, 3)
    private val tub = ServiceType("t", 1, "wash_tub", "Lavado", "tiered", "tina", true, 1)
    private fun option(id: String, service: String, name: String, order: Int, min: Int? = null, max: Int? = null, active: Boolean = true) =
        ServiceOption(id, 1, service, id, name, min, max, active, order)
    private val options = listOf(
        option("N2", "h", "Nivel 2 (1 a 4 piezas)", 0, 1, 4), option("N3", "h", "Nivel 3 (5 a 9 piezas)", 1, 5, 9), option("N4", "h", "Nivel 4 (10 a 13 piezas)", 2, 10, 13),
        option("G", "t", "Grande", 0), option("P", "t", "Pequeño", 1), option("V", "t", "Vieja", 2, active = false),
    )
    private val book = PriceBook(
        listOf(byHand, tub), options,
        options.mapIndexed { i, it -> ServicePrice("p$i", 1, it.serviceTypeId, it.id, 500L * (i + 1), "2026-01-01", null) }, emptyList(), "2026-12-25",
    )
    private val drafts = optionDrafts(byHand, book)

    private fun ranges(list: List<OptionDraft>) = list.map { it.min to it.max }

    @Test
    fun `se leen las que se ofrecen, con el nombre sin las piezas`() {
        assertEquals(listOf("Nivel 2", "Nivel 3", "Nivel 4"), drafts.map { it.name })
        assertEquals(listOf("1 a 4 piezas", "5 a 9 piezas", "10 a 13 piezas"), drafts.map { it.range })
        assertEquals(listOf<Long?>(500, 1000, 1500), drafts.map { it.price })
        assertEquals(listOf("Grande", "Pequeño"), optionDrafts(tub, book).map { it.name })
        assertNull(optionDrafts(tub, book).first().range)
    }

    @Test
    fun `alargar una corre el principio de la que sigue`() {
        val longer = drafts.toMutableList().also { it[0] = it[0].copy(max = 6) }.chained()
        assertEquals(listOf(1 to 6, 7 to 9, 10 to 13), ranges(longer))
        // Y el nombre va con el rango: es lo que se copia en la boleta.
        assertEquals(listOf("Nivel 2 (1 a 6 piezas)", "Nivel 3 (7 a 9 piezas)", "Nivel 4 (10 a 13 piezas)"), longer.map { it.fullName })
        assertEquals("Lavado a mano, 1 a 6 piezas", chargeLabel("Lavado a mano — ${longer[0].fullName}"))
    }

    @Test
    fun `no puede comerse a la que sigue`() {
        assertEquals(8, drafts.reach(0))
        assertEquals(12, drafts.reach(1))
        assertNull(drafts.reach(2))
    }

    @Test
    fun `quitar una deja sus piezas a la que sigue`() {
        assertEquals(listOf(1 to 4, 5 to 13), ranges(drafts.withoutRange(1)))
        assertEquals(listOf(1 to 9, 10 to 13), ranges(drafts.withoutRange(0)))
        assertEquals(listOf(1 to 4, 5 to 9), ranges(drafts.withoutRange(2)))
    }

    @Test
    fun `agregar una mas sigue donde termino la ultima, o la parte si no tenia tope`() {
        val more = OptionDraft(null, "", 2000)
        val open = drafts.plusRange(14, more)
        assertEquals(listOf(1 to 4, 5 to 9, 10 to 13, 14 to null), ranges(open))
        assertEquals("14 piezas o más", open.last().fullName)
        assertEquals(listOf(1 to 4, 5 to 9, 10 to 13, 14 to 19, 20 to null), ranges(open.plusRange(20, more)))
        assertEquals(listOf(1 to null), ranges(emptyList<OptionDraft>().plusRange(1, more)))
    }

    @Test
    fun `los rangos se dicen como se hablan`() {
        assertEquals("1 pieza", rangeLabel(1, 1))
        assertEquals("1 pieza o más", rangeLabel(1, null))
        assertEquals("1 a 4 piezas", rangeLabel(null, 4))
        assertNull(rangeLabel(null, null))
    }
}
