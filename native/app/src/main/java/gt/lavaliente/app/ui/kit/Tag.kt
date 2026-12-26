package gt.lavaliente.app.ui.kit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gt.lavaliente.app.data.db.Stage
import gt.lavaliente.app.data.db.Ticket
import gt.lavaliente.app.ui.theme.Tone
import gt.lavaliente.app.ui.theme.Type

/** El tono para escribir sobre cada momento de la ropa. */
val Stage.color: Color get() = when (this) {
    Stage.RECEIVED -> Tone.Gris
    Stage.WASHING -> Tone.Cielo
    Stage.READY -> Tone.Verde
    Stage.DELIVERED -> Tone.Gris
    Stage.CANCELLED -> Tone.Rojo
}

val Stage.soft: Color get() = Tone.soft(color)

/** Las esquinas cortadas y el agujero de la etiqueta que se amarra a la bolsa. */
private fun DrawScope.drawTag(color: Color, hole: Color) {
    val h = size.height
    val w = size.width
    val cut = h * 0.27f
    val r = h * 0.2f
    val body = Path().apply {
        moveTo(cut + r * 0.5f, 0f)
        lineTo(w - r, 0f)
        quadraticTo(w, 0f, w, r)
        lineTo(w, h - r)
        quadraticTo(w, h, w - r, h)
        lineTo(cut + r * 0.5f, h)
        quadraticTo(cut, h, cut * 0.72f, h - cut * 0.28f)
        quadraticTo(0f, h - cut, 0f, h - cut * 1.35f)
        lineTo(0f, cut * 1.35f)
        quadraticTo(0f, cut, cut * 0.72f, cut * 0.28f)
        quadraticTo(cut, 0f, cut + r * 0.5f, 0f)
        close()
    }
    drawPath(body, color)
    drawCircle(hole, radius = h * 0.075f, center = Offset(h * 0.2f, h / 2))
}

/**
 * La etiqueta de la ropa: el número de la boleta, grande y del color de su
 * momento. Es la misma que va en la bolsa, y lo primero que se busca con la vista.
 */
@Composable
fun Tag(ticket: Ticket, modifier: Modifier = Modifier, height: Dp = 56.dp, stage: Stage = ticket.stage, on: Color = Tone.Blanco) =
    Tag(ticket.folio, ticket.folioHint, stage.color, stage.soft, modifier, height, on)

@Composable
fun Tag(number: String, hint: String?, color: Color, fill: Color, modifier: Modifier = Modifier, height: Dp = 56.dp, on: Color = Tone.Blanco) {
    val h = height.value
    val size = when {
        number.length <= 3 -> 0.5f
        number.length <= 5 -> 0.4f
        else -> 0.32f
    }
    Box(
        modifier.height(height).widthIn(min = height * 1.75f)
            .drawBehind { drawTag(fill, on) }
            .padding(start = height * 0.36f, end = height * 0.2f)
            .clearAndSetSemantics { contentDescription = "Boleta $number" },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val scale = if (hint == null) size else size * 0.82f
            Text(
                number,
                style = Type.Huge.copy(fontSize = (h * scale).sp, lineHeight = (h * scale * 1.02f).sp, textAlign = TextAlign.Center, letterSpacing = (-0.02f * h).sp),
                color = color,
                maxLines = 1,
                softWrap = false,
            )
            if (hint != null) {
                Text(
                    hint,
                    style = Type.Small.copy(fontSize = (h * 0.22f).sp, lineHeight = (h * 0.25f).sp),
                    color = color,
                        maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
