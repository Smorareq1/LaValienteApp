package gt.lavaliente.app.data

import gt.lavaliente.app.core.Days
import gt.lavaliente.app.data.db.GarmentType
import gt.lavaliente.app.data.db.Outbox
import gt.lavaliente.app.data.db.UseCount
import gt.lavaliente.app.data.db.chargeLabel
import gt.lavaliente.app.data.net.spanishReason
import gt.lavaliente.app.data.net.str
import gt.lavaliente.app.data.sync.Dispatch
import gt.lavaliente.app.data.sync.FeedWriter
import gt.lavaliente.app.data.sync.camel
import gt.lavaliente.app.data.sync.columnValue
import gt.lavaliente.app.data.sync.tableOf
import gt.lavaliente.app.ui.kit.PadText
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DispatchTest {
    private var seq = 0L
    private fun op(root: String, dependsOn: String? = null, state: String = "queued", notBefore: Long = 0, entity: String = root, base: Int? = null) =
        Outbox(++seq, "op$seq", "order", "update", entity, root, dependsOn, base, "{}", 0, notBefore, state, title = "")

    @Test
    fun `lo detenido solo detiene a su boleta`() {
        val queue = listOf(op("a", state = "stuck"), op("b"), op("a"), op("c", notBefore = 100), op("c"), op("d"))
        assertEquals(listOf("b", "d"), Dispatch.next(queue, now = 50).map { it.rootId })
        assertEquals(listOf("b", "c", "c", "d"), Dispatch.next(queue, now = 100).map { it.rootId })
    }

    @Test
    fun `la boleta espera a su cliente nuevo`() {
        val queue = listOf(op("cliente", state = "stuck"), op("boleta", dependsOn = "cliente"), op("boleta"), op("otra"))
        assertEquals(listOf("otra"), Dispatch.next(queue, 0).map { it.rootId })
    }

    @Test
    fun `nadie se adelanta cuando el envio se llena`() {
        val queue = List(Dispatch.BATCH) { op("r$it") } + op("ultima") + op("ultima")
        assertEquals(Dispatch.BATCH, Dispatch.next(queue, 0).size)
        assertFalse(Dispatch.next(queue, 0).any { it.rootId == "ultima" })
    }

    @Test
    fun `la segunda edicion de una fila no declara version`() {
        val wire = Dispatch.toWire(listOf(op("a", base = 3), op("a", base = 3), op("b", base = 0)))
        assertEquals(listOf("3", null, null), wire.map { it.str("base_version") })
    }
}

class FeedColumnsTest {
    @Test
    fun `cada valor llega como lo guarda su columna`() {
        assertEquals(7500L, columnValue(JsonPrimitive("75.00"), integer = true))
        assertEquals(3L, columnValue(JsonPrimitive(3), integer = true))
        assertEquals(1L, columnValue(JsonPrimitive(true), integer = true))
        assertEquals(Days.parseInstant("2026-07-21T04:30:00Z"), columnValue(JsonPrimitive("2026-07-21T04:30:00Z"), integer = true))
        assertEquals("10492", columnValue(JsonPrimitive("10492"), integer = false))
        assertEquals("[\"dry\"]", columnValue(JsonArray(listOf(JsonPrimitive("dry"))), integer = false))
        assertNull(columnValue(JsonNull, integer = true))
        assertNull(columnValue(null, integer = false))
    }

    @Test
    fun `los nombres del servidor caen en su lugar`() {
        assertEquals("quantityDelivered", camel("quantity_delivered"))
        assertEquals("id", camel("id"))
        assertEquals("orders", tableOf("order"))
        assertEquals("expense", tableOf("expense"))
    }
}

class BookletTest {
    @Test
    fun `sigue el talonario que se esta usando`() {
        assertEquals("10493", Tickets.nextSerial(listOf("10492", "10491", "10489")))
        assertEquals("0043", Tickets.nextSerial(listOf("0041", "0042")))
        assertEquals("501", Tickets.nextSerial(listOf("500", "10492")))
    }

    @Test
    fun `no inventa cuando no hay de donde`() {
        assertNull(Tickets.nextSerial(emptyList()))
        assertNull(Tickets.nextSerial(listOf("", "10492")))
        assertNull(Tickets.nextSerial(listOf("A-12")))
    }
}

class GarmentOrderTest {
    private fun garment(id: String, sort: Int) = GarmentType(id, 1, id, null, true, sort)
    private val all = listOf(garment("camisa", 0), garment("toalla", 1), garment("edredon", 2))

    @Test
    fun `primero lo que mas llega y despues quieto`() {
        val order = GarmentOrder.of(all, listOf(UseCount("edredon", 9), UseCount("toalla", 4)), today = 100)
        assertEquals(listOf("edredon", "toalla", "camisa"), order.ids)
        assertFalse(order.isStale(106, 20))
        assertTrue(order.isStale(107, 13))
        assertTrue(order.isStale(101, 27))
        assertTrue(order.isStale(99, 13))
        assertEquals(order, GarmentOrder.parse(order.toString()))
    }

    @Test
    fun `una prenda nueva entra al final`() {
        val order = GarmentOrder(100, 13, listOf("edredon", "toalla", "camisa"))
        assertEquals(listOf("edredon", "toalla", "camisa", "gorra"), order.sort(all + garment("gorra", 0)).map { it.id })
    }

    @Test
    fun `lo guardado a medias se ignora`() {
        assertNull(GarmentOrder.parse(null))
        assertNull(GarmentOrder.parse("x"))
        assertNull(GarmentOrder.parse("a|b|c"))
    }
}

class WordsTest {
    @Test
    fun `los cobros se leen sin repetirse`() {
        assertEquals("Lavado por tina grande", chargeLabel("Lavado por tina — Tina grande"))
        assertEquals("Secado 40 min", chargeLabel("Secado — Secado 40 min"))
        assertEquals("Lavado a mano, 5 a 9 piezas", chargeLabel("Lavado a mano — Nivel 3 (5 a 9 piezas)"))
        assertEquals("Lavado por peso", chargeLabel("Lavado por peso"))
        assertEquals("Lavado por peso, 8.5 libras", chargeLabel("Lavado por peso", 850))
        assertEquals("Lavado por peso, 12 libras", chargeLabel("Lavado por peso", 1200))
        assertEquals("2 × Secado 40 min", chargeLabel("Secado — Secado 40 min", 200))
        assertEquals("Spin", chargeLabel("Spin", 100))
    }

    @Test
    fun `al bajar todo se quita lo que el servidor ya no tiene, menos lo que falta por subir`() {
        val pagos = listOf("p1" to "boleta1", "p2" to "boleta2", "p3" to "boleta3")
        assertEquals(listOf("p2"), FeedWriter.leftovers(pagos, seen = setOf("p1"), busy = setOf("boleta3")))
        assertEquals(emptyList<String>(), FeedWriter.leftovers(pagos, seen = setOf("p1", "p2", "p3"), busy = emptySet()))
    }

    @Test
    fun `los rechazos se explican en espanol`() {
        assertEquals("La boleta 10492 ya está anotada en otro pedido. Cambiale el número.", spanishReason("Booklet 10492 has already been used"))
        assertEquals("El pago es mayor que lo que debe (Q25.00).", spanishReason("A payment cannot be larger than the balance of 25.00."))
        assertTrue(spanishReason("Day 2026-07-20 is already closed.").startsWith("La caja del 20 de julio"))
        assertFalse(spanishReason("psycopg.errors.UniqueViolation").contains("psycopg"))
    }

    @Test
    fun `el teclado no deja escribir disparates`() {
        fun type(keys: String) = keys.fold("") { text, key -> PadText.press(text, key.toString()) }
        assertEquals("12.55", type("12.555"))
        assertEquals("0.5", type(".5"))
        assertEquals("7", type("07"))
        assertEquals("12345", type("123456"))
        assertEquals("1.5", type("1..5"))
        assertEquals("1", PadText.press("12", PadText.BACK))
        assertEquals(1250L, PadText.value("12.5"))
        assertEquals(1200L, PadText.value("12."))
        assertEquals(0L, PadText.value(""))
        assertEquals("12.5", PadText.of(1250))
        assertEquals("100", PadText.of(10_000))
    }
}
