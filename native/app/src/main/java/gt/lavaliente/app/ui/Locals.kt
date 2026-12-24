package gt.lavaliente.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import gt.lavaliente.app.Container
import gt.lavaliente.app.Core
import gt.lavaliente.app.core.Access
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.whatsappNumber
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

val LocalContainer = staticCompositionLocalOf<Container> { error("sin contenedor") }
val LocalCore = staticCompositionLocalOf<Core> { error("sin base") }
val LocalNav = staticCompositionLocalOf<Nav> { error("sin navegación") }
val LocalAccess = staticCompositionLocalOf { Access.NONE }

/** El día del negocio. El teléfono pasa la noche con la app abierta, y en la
 *  mañana «hoy» tiene que ser hoy sin que nadie la cierre. */
val LocalToday = compositionLocalOf { Days.today() }

@Composable
fun rememberToday(): LocalDate {
    val owner = LocalLifecycleOwner.current
    val day by produceState(Days.today(), owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = Days.today()
                delay((Days.startOf(value.plusDays(1)) - System.currentTimeMillis()).coerceIn(500, 60_000))
            }
        }
    }
    return day
}

@Composable
fun <T> Flow<T>.live(initial: T): State<T> = collectAsStateWithLifecycle(initial)

/**
 * La navegación vista desde una pantalla: solo obedece mientras esa pantalla
 * sigue siendo la de arriba.
 *
 * Un doble toque no abre dos veces lo mismo ni se sale de dos pantallas, y si
 * algo termina de guardarse cuando ya tocaron «atrás», no se lleva otra de paso.
 */
class Nav(private val controller: NavHostController, private val screen: NavBackStackEntry) {
    private val onTop get() = controller.currentBackStackEntry?.id == screen.id

    fun open(route: Any) {
        if (onTop) controller.navigate(route)
    }

    fun back() {
        if (onTop) controller.popBackStack()
    }

    /** Irse de aquí para llegar allá: «atrás» ya no vuelve a esta. */
    fun replace(route: Any) {
        if (!onTop) return
        controller.popBackStack()
        controller.navigate(route)
    }

    /** Salir también de la pantalla desde la que se llegó, si fue [from]. */
    fun backPast(from: Any) {
        if (onTop && !controller.popBackStack(from, inclusive = true)) controller.popBackStack()
    }
}

/**
 * Abre la conversación con el mensaje ya escrito; solo falta tocar enviar. Sin
 * WhatsApp, o sin un número que sirva, se ofrece compartirlo por otro lado.
 */
fun Context.whatsapp(phone: String?, message: String) {
    val number = whatsappNumber(phone)
    if (number != null) {
        val link = "https://wa.me/$number?text=${Uri.encode(message)}".toUri()
        for (app in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, link).setPackage(app))
                return
            } catch (_: ActivityNotFoundException) {
                // no está instalada: se prueba la siguiente
            }
        }
    }
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message.replace("*", ""))
    startActivity(Intent.createChooser(send, "Mandar mensaje"))
}

fun Context.dial(phone: String) {
    try {
        startActivity(Intent(Intent.ACTION_DIAL, "tel:${Uri.encode(phone)}".toUri()))
    } catch (_: ActivityNotFoundException) {
        // una tableta sin teléfono: no hay a quién llamar
    }
}
