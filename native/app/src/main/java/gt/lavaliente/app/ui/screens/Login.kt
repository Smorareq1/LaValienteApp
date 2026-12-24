package gt.lavaliente.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import gt.lavaliente.app.R
import gt.lavaliente.app.data.Session
import gt.lavaliente.app.data.net.friendly
import gt.lavaliente.app.data.sync.Trouble
import gt.lavaliente.app.ui.LocalContainer
import gt.lavaliente.app.ui.LocalCore
import gt.lavaliente.app.ui.kit.BigButton
import gt.lavaliente.app.ui.kit.Field
import gt.lavaliente.app.ui.kit.IconAction
import gt.lavaliente.app.ui.kit.Note
import gt.lavaliente.app.ui.kit.QuietButton
import gt.lavaliente.app.ui.kit.Washer
import gt.lavaliente.app.ui.live
import gt.lavaliente.app.ui.theme.Tone
import gt.lavaliente.app.ui.theme.Type
import kotlinx.coroutines.launch

@Composable
fun LoginScreen(state: Session.SignedOut) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalFocusManager.current
    var user by rememberSaveable { mutableStateOf(state.username.orEmpty()) }
    var password by rememberSaveable { mutableStateOf("") }
    var visible by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val passwordFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) { if (user.isNotEmpty()) runCatching { passwordFocus.requestFocus() } }

    fun enter() {
        if (busy) return
        if (user.isBlank() || password.isEmpty()) {
            error = "Escribí tu usuario y tu contraseña."
            return
        }
        keyboard.clearFocus()
        busy = true
        error = null
        scope.launch {
            try {
                container.sessions.signIn(user, password)
                container.sync.poke()
            } catch (failure: Exception) {
                error = failure.friendly()
            } finally {
                busy = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().background(Tone.Fondo).statusBarsPadding().navigationBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(36.dp))
        Image(painterResource(R.drawable.logo), "La Valiente", Modifier.fillMaxWidth().height(112.dp))
        Spacer(Modifier.height(20.dp))
        if (state.notice != null) Note(state.notice, icon = R.drawable.f_candado)
        Field(
            user, { user = it.trim(); error = null }, "Usuario",
            keyboard = KeyboardType.Email, capitalize = KeyboardCapitalization.None,
            // El último usuario viene puesto; si entra otra persona, se quita de un toque.
            trailing = if (user.isEmpty()) null else ({ IconAction(R.drawable.ic_close, "Escribir otro usuario", Tone.Gris) { user = "" } }),
        )
        Field(
            password, { password = it; error = null }, "Contraseña",
            keyboard = KeyboardType.Password, capitalize = KeyboardCapitalization.None, action = ImeAction.Go, onAction = ::enter,
            transform = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            focus = passwordFocus,
            trailing = {
                IconAction(
                    if (visible) R.drawable.ic_visibility_off else R.drawable.ic_visibility,
                    if (visible) "Esconder la contraseña" else "Ver la contraseña",
                    Tone.Gris,
                ) { visible = !visible }
            },
        )
        if (error != null) Note(error.orEmpty(), icon = R.drawable.f_error, color = Tone.Rojo, soft = Tone.RojoSoft)
        BigButton(if (busy) "Entrando" else "Entrar", ::enter, busy = busy)
        Text(
            "¿Olvidaste tu contraseña? El administrador puede ponerte una nueva desde su teléfono, en Más, Usuarios.",
            Modifier.fillMaxWidth(), style = Type.Small, color = Tone.Gris, textAlign = TextAlign.Center,
        )
    }
}

/** La primera vez hay que traer clientes, precios y boletas. Una sola vez. */
@Composable
fun FirstSyncScreen() {
    val container = LocalContainer.current
    val core = LocalCore.current
    val scope = rememberCoroutineScope()
    val status by core.sync.status.live(core.sync.status.value)
    LaunchedEffect(Unit) { core.sync.poke() }
    Column(
        Modifier.fillMaxSize().background(Tone.Fondo).statusBarsPadding().navigationBarsPadding().padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(painterResource(R.drawable.logo), "La Valiente", Modifier.fillMaxWidth().height(100.dp))
        Spacer(Modifier.height(8.dp))
        val trouble = status.trouble
        if (trouble == null || status.running) {
            Text("Preparando el teléfono", style = Type.Title, textAlign = TextAlign.Center)
            Washer(size = 96.dp)
            Text(
                "Trayendo clientes, precios y boletas. Solo pasa la primera vez.",
                style = Type.Body, color = Tone.Gris, textAlign = TextAlign.Center,
            )
        } else {
            Text(
                when (trouble) {
                    Trouble.OFFLINE -> "No hay internet"
                    Trouble.REVOKED -> "Este teléfono fue dado de baja"
                    Trouble.SERVER -> "El sistema no contestó"
                },
                style = Type.Title, textAlign = TextAlign.Center,
            )
            Text(
                if (trouble == Trouble.REVOKED) {
                    "Pedile al administrador que lo autorice otra vez."
                } else {
                    "La primera vez hace falta señal para traer los clientes y los precios. Después funciona aunque no haya."
                },
                style = Type.Body, color = Tone.Gris, textAlign = TextAlign.Center,
            )
            BigButton("Intentar otra vez", { core.sync.poke() })
            QuietButton("Entrar con otro usuario", { scope.launch { container.sessions.signOut() } })
        }
    }
}
