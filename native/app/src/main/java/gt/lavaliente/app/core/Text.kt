package gt.lavaliente.app.core

import java.text.Normalizer

private val MARKS = Regex("\\p{M}+")
private val SPACES = Regex("\\s+")

/** Sin tildes, sin mayúsculas: "José Pérez" y "jose perez" son la misma búsqueda. */
fun normalized(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").lowercase().replace(SPACES, " ").trim()

fun digits(text: String?): String = text.orEmpty().filter(Char::isDigit)

/** `4815 2964`, que es como se dicta un número en Guatemala. */
fun phoneLabel(raw: String): String {
    val d = digits(raw).removePrefix("502").ifEmpty { digits(raw) }
    return if (d.length == 8) "${d.take(4)} ${d.drop(4)}" else raw
}

/** El número como lo pide WhatsApp, o `null` si no parece un teléfono. */
fun whatsappNumber(raw: String?): String? {
    val d = digits(raw)
    return when {
        d.length == 8 -> "502$d"
        d.length in 10..15 -> d
        else -> null
    }
}

/** El nombre de pila, para saludar en un mensaje. */
fun firstName(full: String): String = full.trim().substringBefore(' ').lowercase().replaceFirstChar { it.uppercase() }

/** `MARTA gonzález` → `Marta González`: se teclea como sea, se guarda bien. */
fun properName(raw: String): String {
    val shouting = raw.none(Char::isLowerCase)
    return raw.trim().split(SPACES).joinToString(" ") { word ->
        val lower = word.lowercase()
        when {
            lower in PARTICLES -> lower
            // «Hotel SA», «McDonald»: escrito así a propósito.
            !shouting && word.length <= 3 && word.any(Char::isUpperCase) -> word.replaceFirstChar { it.uppercase() }
            word.firstOrNull()?.isUpperCase() == true && word.any(Char::isLowerCase) -> word
            else -> lower.replaceFirstChar { it.uppercase() }
        }
    }.replaceFirstChar { it.uppercase() }
}

private val PARTICLES = setOf("de", "del", "la", "las", "los", "y")
