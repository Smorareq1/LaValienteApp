package gt.lavaliente.app.ui.kit

import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import gt.lavaliente.app.ui.theme.Tone
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay

/** Quien apagó las animaciones del teléfono no ve moverse nada aquí tampoco. */
@Composable
fun stillness(): Boolean {
    val context = LocalContext.current
    return remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}

/**
 * Segundos que han pasado, para mover lo que se mueve solo.
 *
 * El teléfono pasa el día encendido en el mostrador: a los [forSeconds] segundos
 * se queda quieto y deja de gastar batería. Cuando [wake] cambia, vuelve a andar.
 */
@Composable
fun rememberClock(running: Boolean = true, forSeconds: Float = Float.MAX_VALUE, wake: Any? = null): FloatState {
    val time = remember { mutableFloatStateOf(0f) }
    val still = stillness()
    LaunchedEffect(running, still, wake) {
        if (!running || still) return@LaunchedEffect
        val begun = time.floatValue
        var start = 0L
        while (time.floatValue - begun < forSeconds) {
            withFrameNanos { now ->
                if (start == 0L) start = now
                time.floatValue = begun + (now - start) / 1e9f
            }
            // Treinta cuadros por segundo alcanzan para un poco de agua.
            delay(16)
        }
    }
    return time
}

private val WATER = Color(0xFFF9C9DF)
private val GLASS = Color(0xFFE8F2F9)

/**
 * La lavadora de los dibujos, con el agua viva. Solo se mueve mientras algo está
 * pasando de verdad: ropa lavándose, datos en camino.
 */
@Composable
fun Washer(modifier: Modifier = Modifier, size: Dp = 72.dp, spinning: Boolean = true, forSeconds: Float = Float.MAX_VALUE) {
    val clock = rememberClock(spinning, forSeconds)
    val drum = remember { Path().apply { addOval(Rect(Offset(24f, 28.6f), 10.4f)) } }
    val wave = remember { Path() }
    Canvas(modifier.size(size)) {
        val t = clock.floatValue
        val line = Stroke(1.7f, cap = StrokeCap.Round)
        scale(this.size.width / 48f, this.size.height / 48f, Offset.Zero) {
            drawRoundRect(Color.White, Offset(7f, 4.4f), Size(34f, 39.2f), CornerRadius(6f))
            drawRoundRect(Tone.Tinta, Offset(7f, 4.4f), Size(34f, 39.2f), CornerRadius(6f), line)
            drawLine(Tone.Tinta, Offset(7.4f, 14f), Offset(40.6f, 14f), 1.7f)
            drawCircle(Tone.Magenta, 1.7f, Offset(13.4f, 9.3f))
            drawLine(Tone.Tinta, Offset(28.6f, 9.3f), Offset(35f, 9.3f), 1.7f, StrokeCap.Round)
            clipPath(drum) {
                drawRect(GLASS, Offset(12f, 17f), Size(24f, 24f))
                wave.reset()
                wave.moveTo(13f, 41f)
                var x = 13f
                while (x <= 35f) {
                    wave.lineTo(x, 28.8f + sin(x * 0.5f + t * 3.6f) * 1.3f)
                    x += 0.5f
                }
                wave.lineTo(35f, 41f)
                wave.close()
                drawPath(wave, WATER)
                for (i in 0..3) {
                    val way = (t * 0.45f + i * 0.27f) % 1f
                    drawCircle(Color.White, 0.7f + (i % 2) * 0.5f, Offset(18.5f + i * 3.6f, 38f - way * 8.5f), alpha = 1f - way)
                }
            }
            drawCircle(Tone.Tinta, 10.4f, Offset(24f, 28.6f), style = line)
        }
    }
}

private class Bubble(random: Random) {
    val x = random.nextFloat()
    val size = 0.35f + random.nextFloat() * 0.65f
    val speed = 0.7f + random.nextFloat() * 0.6f
    val phase = random.nextFloat()
}

/** El fucsia de la marca, más hondo: el color del agua dentro de un bloque fucsia. */
val DEEP = Color(0xFFA30A5F)

/** El tono del agua en un bloque de este color. Siempre más oscuro: el texto blanco de encima se lee mejor, no peor. */
fun deeper(block: Color): Color = when (block) {
    Tone.Magenta -> DEEP
    Tone.Rojo -> Color(0xFF94190F)
    else -> lerp(block, Color.Black, 0.2f)
}

/**
 * El agua de la marca: llega hasta [level], con oleaje y unas pocas burbujas finas.
 *
 * Es el fondo de los bloques fucsia. Al subir de [level] el agua sube, así que
 * también sirve para decir cuánto se lleva hecho.
 */
@Composable
fun Water(
    modifier: Modifier = Modifier,
    water: Color = DEEP,
    foam: Color = Tone.Blanco,
    level: Float = 0.5f,
    bubbles: Int = 7,
    biggest: Dp = 8.dp,
    forSeconds: Float = 9f,
) {
    val seeds = remember(bubbles) { Random(11).let { r -> List(bubbles) { Bubble(r) } } }
    val clock = rememberClock(forSeconds = forSeconds, wake = level)
    val height by animateFloatAsState(level, tween(900), label = "agua")
    val wave = remember { Path() }
    Canvas(modifier) {
        val t = clock.floatValue
        val top = size.height * (1f - height)
        for (layer in 0..1) {
            wave.reset()
            wave.moveTo(0f, size.height)
            var x = 0f
            while (x <= size.width + 8f) {
                val way = x / size.width
                wave.lineTo(x, top + layer * 8.dp.toPx() + sin(way * 8f + t * (1f + layer * 0.45f) + layer * 2.2f) * 4.dp.toPx())
                x += 8f
            }
            wave.lineTo(size.width, size.height)
            wave.close()
            // La primera capa deja ver el bloque; la segunda es el agua honda.
            drawPath(wave, water, alpha = if (layer == 0) 0.5f else 1f)
        }
        seeds.forEach { b ->
            val way = (t / 7f * b.speed + b.phase) % 1f
            val r = biggest.toPx() * b.size
            val center = Offset(b.x * size.width + sin(way * 5f + b.phase * 6f) * r * 0.5f, size.height + r - way * (size.height * height + r))
            val alpha = (way * 5f).coerceAtMost(1f) * ((1f - way) * 4f).coerceAtMost(1f)
            drawCircle(foam, r, center, alpha = 0.34f * alpha, style = Stroke(1.3.dp.toPx()))
        }
    }
}
