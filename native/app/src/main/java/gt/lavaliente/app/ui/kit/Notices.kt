package gt.lavaliente.app.ui.kit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import gt.lavaliente.app.R
import gt.lavaliente.app.data.net.friendly
import gt.lavaliente.app.data.sync.Store
import gt.lavaliente.app.data.sync.UndoToken
import gt.lavaliente.app.ui.theme.Tone
import gt.lavaliente.app.ui.theme.Type
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Lo que se dice abajo después de hacer algo. */
data class Notice(val text: String, val bad: Boolean = false, val undo: UndoToken? = null, val after: (() -> Unit)? = null)

/**
 * El lugar donde la app contesta "ya quedó".
 *
 * Casi todo se puede deshacer aquí mismo, y por eso casi nada pregunta "¿está
 * seguro?" antes: equivocarse no cuesta nada, y hacerlo bien cuesta un toque menos.
 */
class Notices(private val store: () -> Store) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var current by mutableStateOf<Notice?>(null)
        private set

    fun say(text: String) {
        current = Notice(text)
    }

    fun fail(text: String) {
        current = Notice(text, bad = true)
    }

    fun done(text: String, undo: UndoToken?, afterUndo: (() -> Unit)? = null) {
        current = Notice(text, undo = undo, after = afterUndo)
    }

    fun clear() {
        current = null
    }

    /**
     * Hacer algo y, si falla, decirlo en español.
     *
     * No depende de la pantalla que lo pidió: cerrar un panel o tocar «atrás»
     * mientras se guarda no puede dejar el trabajo a medias ni sin su aviso.
     */
    fun attempt(onEnd: () -> Unit = {}, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                android.util.Log.w("Valiente", "Acción fallida", error)
                fail(error.friendly())
            } finally {
                onEnd()
            }
        }
    }

    fun undo(notice: Notice) {
        val token = notice.undo ?: return
        current = null
        attempt {
            if (store().undo(token)) {
                say("Listo, quedó como estaba.")
                notice.after?.invoke()
            } else {
                fail("Ya se había enviado. Corregilo desde la boleta o la caja.")
            }
        }
    }
}

val LocalNotices = staticCompositionLocalOf<Notices> { error("sin avisos") }

@Composable
fun NoticeBar(notices: Notices, modifier: Modifier = Modifier) {
    val floor = LocalFloor.current.height
    val density = LocalDensity.current
    val rest = WindowInsets.navigationBars.union(WindowInsets.ime).getBottom(density)
    val lift by animateIntAsState(maxOf(floor, rest), label = "aviso")
    val notice = notices.current
    var shown by remember { mutableStateOf<Notice?>(null) }
    if (notice != null) shown = notice
    val left = remember { Animatable(1f) }
    LaunchedEffect(notice) {
        if (notice == null) return@LaunchedEffect
        left.snapTo(1f)
        val time = if (notice.undo != null) Store.UNDO_WINDOW else if (notice.bad) 6_000L else 3_500L
        left.animateTo(0f, tween(time.toInt(), easing = LinearEasing))
        if (notices.current === notice) notices.clear()
    }
    AnimatedVisibility(
        notice != null, modifier.padding(bottom = with(density) { lift.toDp() }),
        enter = slideInVertically { it / 2 } + fadeIn(), exit = fadeOut(),
    ) {
        val item = shown ?: return@AnimatedVisibility
        val color = if (item.bad) Tone.Rojo else Tone.Verde
        val shape = RoundedCornerShape(24.dp)
        CompositionLocalProvider(LocalOnCard provides true) {
            Column(
                Modifier.padding(12.dp).fillMaxWidth().lifted(shape, 18.dp).background(Tone.Blanco, shape).border(1.dp, Tone.Linea, shape)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconChip(if (item.bad) R.drawable.ic_error else R.drawable.ic_check, Tone.soft(color), 40.dp, color)
                    Spacer(Modifier.width(12.dp))
                    Text(item.text, Modifier.weight(1f), style = Type.Strong)
                    if (item.undo != null) {
                        Spacer(Modifier.width(10.dp))
                        QuietButton("Deshacer", { notices.undo(item) }, color = Tone.Magenta)
                    }
                }
                if (item.undo != null) {
                    // Lo que queda de tiempo para arrepentirse.
                    Box(Modifier.padding(horizontal = 18.dp).padding(bottom = 10.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(Tone.Fondo)) {
                        Box(Modifier.fillMaxWidth(left.value).height(4.dp).clip(CircleShape).background(Tone.Magenta))
                    }
                }
            }
        }
    }
}
