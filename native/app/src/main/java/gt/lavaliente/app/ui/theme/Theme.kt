package gt.lavaliente.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import gt.lavaliente.app.R

/**
 * Blanco, un fondo apenas gris y un solo color fuerte: el fucsia del logo.
 *
 * El fucsia marca lo que se toca y lo que está elegido. Los demás tonos solo
 * dicen el estado de algo —debe, lista, anulada—, siempre en pequeño y nunca
 * solos: van con una palabra o un dibujo al lado.
 */
object Tone {
    val Magenta = Color(0xFFC70F75)
    val MagentaSoft = Color(0xFFFDEAF3)

    /** Lo que está en marcha: lavando, subiendo. El celeste del logo. */
    val Cielo = Color(0xFF0B6A99)
    val CieloSoft = Color(0xFFE7F3FA)

    /** Dinero que entra, ropa lista, todo en orden. */
    val Verde = Color(0xFF0B7046)
    val VerdeSoft = Color(0xFFE6F5ED)

    /** Debe, falta, ojo con esto. */
    val Ambar = Color(0xFF8F4A00)
    val AmbarSoft = Color(0xFFFEF2DF)

    /** Dinero que sale, anular, borrar. */
    val Rojo = Color(0xFFB8291E)
    val RojoSoft = Color(0xFFFDEBE9)

    val Tinta = Color(0xFF231B2B)
    val Gris = Color(0xFF665F70)
    val GrisSoft = Color(0xFFEFEDF2)
    val Linea = Color(0xFFE6E3EB)
    val Fondo = Color(0xFFF6F5F8)
    val Blanco = Color.White

    /** El fondo tenue que le toca a cada tono de escribir. */
    fun soft(tone: Color): Color = when (tone) {
        Magenta -> MagentaSoft
        Cielo -> CieloSoft
        Verde -> VerdeSoft
        Ambar -> AmbarSoft
        Rojo -> RojoSoft
        else -> GrisSoft
    }
}

@OptIn(ExperimentalTextApi::class)
private fun manrope(weight: FontWeight) =
    Font(R.font.manrope, weight = weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

val Manrope = FontFamily(
    manrope(FontWeight.Medium),
    manrope(FontWeight.SemiBold),
    manrope(FontWeight.Bold),
    manrope(FontWeight.ExtraBold),
)

private fun style(size: Int, line: Int, weight: FontWeight, tight: Float = 0f) =
    TextStyle(fontFamily = Manrope, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = tight.sp, color = Tone.Tinta)

/** Pocos tamaños y todos grandes: se lee de pie, con prisa y a un brazo de distancia. */
object Type {
    val Huge = style(44, 50, FontWeight.ExtraBold, -1.4f)
    val Big = style(31, 36, FontWeight.ExtraBold, -0.8f)
    val Title = style(25, 31, FontWeight.ExtraBold, -0.6f)
    val Head = style(20, 26, FontWeight.Bold, -0.3f)
    val Strong = style(17, 23, FontWeight.Bold, -0.1f)
    val Body = style(17, 25, FontWeight.Medium)
    val Small = style(15, 20, FontWeight.SemiBold)
    val Button = style(19, 24, FontWeight.Bold, -0.2f)
}

@Composable
fun ValienteTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Tone.Magenta,
            onPrimary = Tone.Blanco,
            primaryContainer = Tone.MagentaSoft,
            onPrimaryContainer = Tone.Tinta,
            secondary = Tone.Cielo,
            onSecondary = Tone.Blanco,
            background = Tone.Fondo,
            onBackground = Tone.Tinta,
            surface = Tone.Blanco,
            onSurface = Tone.Tinta,
            surfaceVariant = Tone.Fondo,
            onSurfaceVariant = Tone.Gris,
            surfaceContainerLow = Tone.Blanco,
            surfaceContainer = Tone.Blanco,
            surfaceContainerHigh = Tone.Blanco,
            surfaceContainerHighest = Tone.Fondo,
            outline = Tone.Linea,
            outlineVariant = Tone.Linea,
            error = Tone.Rojo,
        ),
        typography = Typography(
            bodyLarge = Type.Body,
            bodyMedium = Type.Body,
            bodySmall = Type.Small,
            titleLarge = Type.Title,
            titleMedium = Type.Head,
            labelLarge = Type.Strong,
            labelMedium = Type.Small,
            labelSmall = Type.Small,
            headlineSmall = Type.Title,
            // El reloj para escoger la hora usa esta.
            displayLarge = Type.Huge,
            displayMedium = Type.Huge,
        ),
        content = content,
    )
}
