package gt.lavaliente.app.data

import gt.lavaliente.app.core.normalized
import gt.lavaliente.app.data.db.Customer
import gt.lavaliente.app.data.sync.FeedWriter
import org.junit.Assert.assertEquals
import org.junit.Test

class CustomersTest {
    private fun person(name: String, phone: String? = null, active: Boolean = true) =
        Customer(name, 1, name, phone, null, null, null, null, active, FeedWriter.searchKey(name, phone))

    private val all = listOf(
        person("Marta González", "4260 1815"),
        person("Elena Caal"),
        person("Elena Pop", active = false),
    )

    private fun found(text: String) = Customers.filter(all, normalized(text)).map { it.fullName }

    @Test
    fun `se encuentra con pedazos del nombre, sin tildes o con el telefono`() {
        assertEquals(listOf("Marta González"), found("mar gon"))
        assertEquals(listOf("Marta González"), found("GONZALEZ"))
        assertEquals(listOf("Marta González"), found("4260 1815"))
        assertEquals(emptyList<String>(), found("pedro"))
    }

    @Test
    fun `los archivados ya no salen, ni buscando ni sin buscar`() {
        assertEquals(listOf("Elena Caal"), found("elena"))
        assertEquals(listOf("Marta González", "Elena Caal"), found(""))
    }

    @Test
    fun `se avisa si ya hay alguien con el mismo nombre, sin contar a los archivados`() {
        assertEquals("Marta González", Customers.namesake(all, " marta GONZALEZ ")?.fullName)
        assertEquals(null, Customers.namesake(all, "Marta"))
        assertEquals(null, Customers.namesake(all, "Elena Pop"))
        assertEquals(null, Customers.namesake(all, ""))
    }
}
