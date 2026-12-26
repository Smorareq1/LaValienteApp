package gt.lavaliente.app.core

/**
 * Lo que una cuenta puede hacer, evaluado igual que en el servidor: una
 * denegación escrita a mano gana siempre, incluso sobre el comodín del dueño.
 *
 * Decide qué botones se ven. Quien de verdad autoriza es el servidor.
 */
class Access(private val granted: Set<String>, private val denied: Set<String>) {
    fun can(code: String): Boolean = code !in denied && (ALL in granted || code in granted)

    companion object {
        const val ALL = "*.*"
        val NONE = Access(emptySet(), emptySet())
    }
}
