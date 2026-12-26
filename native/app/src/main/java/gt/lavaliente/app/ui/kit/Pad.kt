package gt.lavaliente.app.ui.kit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import gt.lavaliente.app.R
import gt.lavaliente.app.core.Fixed2
import gt.lavaliente.app.ui.theme.Tone
import gt.lavaliente.app.ui.theme.Type

/** Lo que va quedando escrito en el teclado: `"12.5"` son Q12.50 o 12.5 libras. */
object PadText {
    fun press(text: String, key: String, maxUnits: Int = 5): String = when (key) {
        BACK -> text.dropLast(1)
        "." -> if ('.' in text) text else text.ifEmpty { "0" } + "."
        else -> {
            val next = if (text == "0") key else text + key
            val units = next.substringBefore('.')
            val decimals = next.substringAfter('.', "")
            if (units.length > maxUnits || decimals.length > 2) text else next
        }
    }

    fun value(text: String): Long = Fixed2.parse(text.removeSuffix(".")) ?: 0

    /** Al revés, para corregir algo ya escrito. */
    fun of(value: Long): String = if (value == 0L) "" else java.math.BigDecimal.valueOf(value, 2).stripTrailingZeros().toPlainString()

    const val BACK = "⌫"
}

private val KEYS = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf(".", "0", PadText.BACK))

/** Teclas grandes en su lugar de siempre, sin que el teclado de Android tape nada. Con [whole], sin punto. */
@Composable
fun Pad(text: String, onText: (String) -> Unit, modifier: Modifier = Modifier, key: Dp = 58.dp, maxUnits: Int = 5, whole: Boolean = false) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        KEYS.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { label ->
                    if (whole && label == ".") {
                        Spacer(Modifier.weight(1f))
                        return@forEach
                    }
                    val erase = label == PadText.BACK
                    Tile(
                        { onText(PadText.press(text, label, maxUnits)) },
                        Modifier.weight(1f).height(key).semantics { if (erase) contentDescription = "Borrar" },
                        Tone.Fondo, haptic = HapticFeedbackType.KeyboardTap,
                    ) {
                        if (erase) Glyph(R.drawable.ic_backspace, Tone.Tinta, 28.dp) else Text(label, style = Type.Title)
                    }
                }
            }
        }
    }
}
