package gt.lavaliente.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class MoneyTest {
    @Test
    fun `ida y vuelta con el servidor`() {
        assertEquals(7500L, Fixed2.parse("75.00"))
        assertEquals(250L, Fixed2.parse("2.5"))
        assertEquals(125_000L, Fixed2.parse("1,250"))
        assertEquals(-2000L, Fixed2.parse("-20.00"))
        assertNull(Fixed2.parse("abc"))
        assertNull(Fixed2.parse(""))
        assertEquals("75.00", Fixed2.wire(7500))
        assertEquals("0.05", Fixed2.wire(5))
        assertEquals("-20.00", Fixed2.wire(-2000))
    }

    @Test
    fun `medio centavo hacia arriba`() {
        assertEquals(13, Fixed2.multiply(25, 50))
        assertEquals(3083, Fixed2.multiply(250, 1233))
    }

    @Test
    fun `se lee como se dice`() {
        assertEquals("Q75", 7500L.quetzales())
        assertEquals("Q12.50", 1250L.quetzales())
        assertEquals("Q1,250", 125_000L.quetzales())
        assertEquals("Q1,234,567.05", 123_456_705L.quetzales())
        assertEquals("-Q20", (-2000L).quetzales())
        assertEquals("12.5", 1250L.quantity())
        assertEquals("30", 3000L.quantity())
    }
}

class DaysTest {
    private val today = LocalDate.of(2026, 12, 23) // miércoles

    @Test
    fun `el dia es el de Guatemala`() {
        assertEquals(LocalDate.of(2026, 7, 20), Days.of(Days.parseInstant("2026-07-21T04:30:00Z")))
        assertEquals(LocalDate.of(2026, 7, 21), Days.of(Days.parseInstant("2026-07-21T06:00:00Z")))
        assertEquals(LocalTime.of(22, 30), Days.timeOf(Days.parseInstant("2026-07-21T04:30:00+00:00")))
        assertEquals(LocalDate.of(2026, 7, 21), Days.of(Days.startOf(LocalDate.of(2026, 7, 21))))
        assertEquals(LocalDate.of(2026, 7, 20), Days.of(Days.startOf(LocalDate.of(2026, 7, 21)) - 1))
    }

    @Test
    fun `los dias se dicen como en la calle`() {
        assertEquals("hoy", today.friendly(today))
        assertEquals("lunes", today.minusDays(2).friendly(today))
        assertEquals("16 dic", today.minusDays(7).friendly(today))
        assertEquals("ayer", today.minusDays(1).said(today))
        assertEquals("el lunes", today.minusDays(2).said(today))
        assertEquals("el 1 de diciembre", today.minusDays(22).said(today))
        assertEquals("el 23 de diciembre de 2025", today.minusYears(1).said(today))
        assertEquals("de hoy", today.since(today))
        assertEquals("del lunes", today.minusDays(2).since(today))
        assertEquals("12:05 pm", LocalTime.of(12, 5).friendly())
        assertEquals("12:30 am", LocalTime.of(0, 30).friendly())
    }
}

class TextTest {
    @Test
    fun `los nombres se guardan bien escritos`() {
        assertEquals("Marta González", properName("  MARTA   gonzález "))
        assertEquals("María de la Cruz", properName("maría DE la cruz"))
        assertEquals("Ana Paz", properName("ANA PAZ"))
        assertEquals("Hotel SA", properName("Hotel SA"))
        assertEquals("Luis McDonald", properName("luis McDonald"))
        assertEquals("", properName("  "))
        assertEquals("Marta", firstName("MARTA GONZÁLEZ"))
    }

    @Test
    fun `se busca sin tildes ni mayusculas`() {
        assertEquals("jose perez", normalized(" José  PÉREZ "))
    }

    @Test
    fun `los telefonos se leen y se marcan`() {
        assertEquals("4815 2964", phoneLabel("48152964"))
        assertEquals("4815 2964", phoneLabel("+502 4815-2964"))
        assertEquals("50248152964", whatsappNumber("4815-2964"))
        assertEquals("50248152964", whatsappNumber("+502 48152964"))
        assertNull(whatsappNumber("123"))
        assertNull(whatsappNumber(null))
    }
}
