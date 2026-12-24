package gt.lavaliente.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import gt.lavaliente.app.R
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.long
import gt.lavaliente.app.data.Session
import gt.lavaliente.app.data.net.WrongPassword
import gt.lavaliente.app.data.net.friendly
import gt.lavaliente.app.data.sync.Trouble
import gt.lavaliente.app.ui.LocalContainer
import gt.lavaliente.app.ui.LocalCore
import gt.lavaliente.app.ui.LocalToday
import gt.lavaliente.app.ui.kit.BigButton
import gt.lavaliente.app.ui.kit.DEEP
import gt.lavaliente.app.ui.kit.Glyph
import gt.lavaliente.app.ui.kit.IconAction
import gt.lavaliente.app.ui.kit.Note
import gt.lavaliente.app.ui.kit.QuietButton
import gt.lavaliente.app.ui.kit.Water
import gt.lavaliente.app.ui.kit.rememberClock
import gt.lavaliente.app.ui.live
import gt.lavaliente.app.ui.theme.Tone
import gt.lavaliente.app.ui.theme.Type
import java.time.LocalTime
import kotlin.math.sin
import kotlinx.coroutines.launch

/**
 * Entrar. A quien marcó «Recordarme» le basta un toque: su contraseña está guardada
 * en el teléfono y aquí solo se ven los puntos, porque a la pantalla nunca llega.
 */
@Composable
fun LoginScreen(state: Session.SignedOut) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalFocusManager.current
    var user by rememberSaveable { mutableStateOf(state.username.orEmpty()) }
    var password by rememberSaveable { mutableStateOf("") }
    /** La contraseña guardada sigue puesta: nadie ha escrito otra. */
    var saved by rememberSaveable { mutableStateOf(state.remembered) }
    var keep by rememberSaveable { mutableStateOf(state.remembered) }
    var notice by rememberSaveable { mutableStateOf(state.notice) }
    var visible by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val userFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val release by container.updates.available.live(container.updates.available.value)

    // Se le pidió la contraseña a quien ya estaba trabajando: que pueda escribirla de una vez.
    LaunchedEffect(Unit) { if (state.notice != null && user.isNotEmpty() && !saved) runCatching { passwordFocus.requestFocus() } }

    fun enter() {
        if (busy) return
        if (user.isBlank() || password.isEmpty() && !saved) {
            error = if (user.isBlank()) "Escribí tu usuario." else "Escribí tu contraseña."
            runCatching { (if (user.isBlank()) userFocus else passwordFocus).requestFocus() }
            return
        }
        busy = true
        error = null
        scope.launch {
            try {
                container.sessions.signIn(user, password.takeUnless { saved }, keep)
                container.sync.poke()
            } catch (wrong: WrongPassword) {
                // El teclado sigue abierto en la contraseña: se escribe otra vez y ya.
                error = if (saved) "La contraseña cambió. Escribí la nueva." else wrong.message
                notice = null // un aviso a la vez, el que sirve ahora
                password = ""
                saved = false
                runCatching { passwordFocus.requestFocus() }
            } catch (failure: Exception) {
                error = failure.friendly()
                keyboard.clearFocus()
            } finally {
                busy = false
            }
        }
    }

    /** Va a entrar otra persona: lo guardado no es suyo. */
    fun someoneElse() {
        if (saved) keep = false
        saved = false
        error = null
    }

    // Teléfono chico con el teclado abierto: que Entrar siga a la vista.
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val tight = typing && LocalConfiguration.current.screenHeightDp < 740
    Welcome(busy, tight) {
        notice?.let { Note(it, icon = R.drawable.f_candado) }
        release?.let { UpdateNote(it) }
        if (!tight) Text("Entrá con tu usuario", style = Type.Title)
        Entry(
            user, { if (it.trim() != user) someoneElse(); user = it.trim() }, "Usuario", R.drawable.f_cliente, ContentType.Username, userFocus,
            KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        ) {
            if (user.isNotEmpty() && !busy) {
                IconAction(R.drawable.ic_close, "Escribir otro usuario", Tone.Gris) {
                    user = ""
                    password = ""
                    someoneElse()
                    runCatching { userFocus.requestFocus() }
                }
            }
        }
        Entry(
            password, { if (it.isNotEmpty()) saved = false; password = it; error = null }, "Contraseña", R.drawable.f_candado, ContentType.Password, passwordFocus,
            KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
            onGo = ::enter, transform = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            already = if (saved) "••••••••" else null,
        ) {
            if (!saved) {
                IconAction(
                    if (visible) R.drawable.ic_visibility_off else R.drawable.ic_visibility,
                    if (visible) "Esconder la contraseña" else "Ver la contraseña", Tone.Gris,
                ) { visible = !visible }
            }
        }
        // Donde no caben los dos, el aviso va primero; la casilla vuelve al escribir.
        if (!tight || error == null) {
            RememberMe(keep) {
                keep = it
                // Quitarlo es olvidar ya, no cuando se vuelva a entrar.
                if (!it && saved) {
                    container.sessions.forget()
                    saved = false
                }
            }
        }
        AnimatedVisibility(error != null) { Note(error.orEmpty(), icon = R.drawable.f_error, color = Tone.Rojo, soft = Tone.RojoSoft) }
        BigButton(if (busy) "Entrando" else "Entrar", ::enter, busy = busy)
        // Con el teclado abierto no cabe, y ahí ya se está escribiendo.
        if (!typing) {
            Text(
                "¿La olvidaste? El administrador te puede poner una nueva.",
                Modifier.fillMaxWidth(), style = Type.Small, color = Tone.Gris, textAlign = TextAlign.Center,
            )
        }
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
    val trouble = status.trouble
    val working = trouble == null || status.running
    Welcome(working) {
        if (working) {
            Text("Preparando el teléfono", style = Type.Title)
            Text("Trayendo clientes, precios y boletas. Solo pasa la primera vez.", style = Type.Body, color = Tone.Gris)
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 10.dp), color = Tone.Magenta, trackColor = Tone.MagentaSoft)
        } else {
            Text(
                when (trouble) {
                    Trouble.REVOKED -> "Este teléfono fue dado de baja"
                    Trouble.SERVER -> "El sistema no contestó"
                    else -> "No hay internet"
                },
                style = Type.Title,
            )
            Text(
                if (trouble == Trouble.REVOKED) {
                    "Pedile al administrador que lo autorice otra vez."
                } else {
                    "La primera vez hace falta señal para traer los clientes y los precios. Después funciona aunque no haya."
                },
                style = Type.Body, color = Tone.Gris,
            )
            BigButton("Intentar otra vez", { core.sync.poke() })
            QuietButton("Entrar con otro usuario", { scope.launch { container.sessions.signOut() } }, Modifier.fillMaxWidth(), fill = Tone.Fondo)
        }
    }
}

/**
 * Dos bloques: arriba la marca, abajo lo que hay que hacer, al alcance del pulgar.
 *
 * El de arriba se queda con el lugar que sobra. Cuando sale el teclado se encoge
 * él, y el botón de entrar nunca queda tapado.
 */
@Composable
private fun Welcome(busy: Boolean, tight: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Tone.Fondo).statusBarsPadding().navigationBarsPadding().imePadding().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Brand(busy, Modifier.weight(1f))
        Box(Modifier.fillMaxWidth().clip(Block).background(Tone.Blanco)) {
            // El agua sigue abajo, apenas rosada, por detrás de lo que se escribe.
            Water(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(76.dp), Tone.MagentaSoft, Tone.Magenta.copy(alpha = 0.6f), level = 0.84f, bubbles = 9, forSeconds = 24f)
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = if (tight) 12.dp else 18.dp),
                verticalArrangement = Arrangement.spacedBy(if (tight) 8.dp else 14.dp),
                content = content,
            )
        }
    }
}

private val Block = RoundedCornerShape(30.dp)

/** La puerta de la lavadora, enorme y en los tonos de la marca. Al entrar, se llena. */
@Composable
private fun Brand(busy: Boolean, modifier: Modifier) {
    val clock = rememberClock(forSeconds = if (busy) Float.MAX_VALUE else 24f)
    val level by animateFloatAsState(if (busy) 0.82f else 0.44f, tween(1800), label = "agua")
    val glass = remember { Path() }
    val wave = remember { Path() }
    BoxWithConstraints(modifier.fillMaxWidth().clip(Block)) {
        // En un teléfono chico con el teclado abierto no queda lugar para la marca.
        if (maxHeight < 70.dp) return@BoxWithConstraints
        val tall = maxHeight > 230.dp
        Canvas(Modifier.fillMaxSize().background(Tone.Magenta)) {
            val t = clock.floatValue
            // La puerta nunca pasa por detrás del logo ni del saludo.
            val floor = size.height - 84.dp.toPx()
            val r = if (tall) minOf(size.width * 0.46f, floor * 0.46f) else size.width * 0.40f
            val center = if (tall) Offset(size.width - r * 0.35f, floor - r * 0.88f) else Offset(size.width - r * 0.2f, size.height * 0.62f)
            drawCircle(Color.White, r, center, alpha = 0.10f)
            drawCircle(Color.White, r * 0.985f, center, alpha = 0.30f, style = Stroke(1.5.dp.toPx()))
            val inner = r * 0.78f
            val box = Rect(center, inner)
            drawCircle(DEEP, inner, center)
            glass.reset()
            glass.addOval(box)
            clipPath(glass) {
                val top = box.bottom - box.height * level
                for (layer in 0..1) {
                    wave.reset()
                    wave.moveTo(box.left, box.bottom)
                    var x = box.left
                    while (x <= box.right + 6f) {
                        val way = (x - box.left) / box.width
                        wave.lineTo(x, top + layer * 7.dp.toPx() + sin(way * 7f + t * (1.1f + layer * 0.5f) + layer * 2f) * 6.dp.toPx())
                        x += 6f
                    }
                    wave.lineTo(box.right, box.bottom)
                    wave.close()
                    drawPath(wave, Color.White, alpha = 0.16f)
                }
                for (i in 0..4) {
                    val way = (t * 0.10f + i * 0.23f) % 1f
                    val at = Offset(box.left + box.width * (0.16f + i * 0.13f), box.bottom - box.height * level * way)
                    drawCircle(Color.White, (3 + i % 3 * 2).dp.toPx(), at, alpha = 0.45f * (1f - way), style = Stroke(1.4.dp.toPx()))
                }
            }
            drawCircle(Color.White, inner, center, alpha = 0.45f, style = Stroke(2.dp.toPx()))
            // El reflejo del vidrio.
            drawArc(
                Color.White, 196f, 44f, false, Offset(center.x - inner * 0.86f, center.y - inner * 0.86f), Size(inner * 1.72f, inner * 1.72f),
                alpha = 0.55f, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        Image(
            painterResource(R.drawable.logo), "La Valiente",
            Modifier.align(if (tall) Alignment.TopStart else Alignment.CenterStart).padding(if (tall) 22.dp else 18.dp).width(if (tall) 214.dp else 150.dp),
            colorFilter = ColorFilter.tint(Color.White),
        )
        if (tall) {
            Column(Modifier.align(Alignment.BottomStart).padding(22.dp)) {
                Text(greeting(), style = Type.Big, color = Color.White)
                Text(LocalToday.current.long().replaceFirstChar(Char::uppercase), style = Type.Strong, color = Color.White.copy(alpha = 0.86f))
            }
        }
    }
}

private fun greeting(): String = when (LocalTime.now(Days.GUATEMALA).hour) {
    in 4..11 -> "Buenos días"
    in 12..18 -> "Buenas tardes"
    else -> "Buenas noches"
}

@Composable
private fun RememberMe(on: Boolean, onChange: (Boolean) -> Unit) {
    val fill by animateColorAsState(if (on) Tone.Magenta else Tone.Fondo, label = "recordarme")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(16.dp)).toggleable(on, role = Role.Checkbox, onValueChange = onChange).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(30.dp).clip(RoundedCornerShape(10.dp)).background(fill).border(2.dp, if (on) Tone.Magenta else Tone.Gris.copy(alpha = 0.55f), RoundedCornerShape(10.dp)),
            Alignment.Center,
        ) {
            if (on) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(20.dp), Color.White)
        }
        Text("Recordarme", style = Type.Body)
    }
}

/** Una casilla grande con su dibujo. Al tocarla se pone blanca y se marca. [already]: lo que se ve si ya hay algo guardado. */
@Composable
private fun Entry(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    icon: Int,
    kind: ContentType,
    focus: FocusRequester,
    options: KeyboardOptions,
    onGo: () -> Unit = {},
    transform: VisualTransformation = VisualTransformation.None,
    already: String? = null,
    trailing: @Composable () -> Unit = {},
) {
    val touch = remember { MutableInteractionSource() }
    val focused by touch.collectIsFocusedAsState()
    BasicTextField(
        value, onChange,
        // El tipo deja que el teléfono ofrezca la contraseña que ya tiene guardada.
        Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = if (already == null) label else "$label guardada"; contentType = kind },
        textStyle = Type.Head, singleLine = true, keyboardOptions = options, keyboardActions = KeyboardActions(onGo = { onGo() }),
        visualTransformation = transform, interactionSource = touch, cursorBrush = SolidColor(Tone.Magenta),
        decorationBox = { inner ->
            Row(
                Modifier.heightIn(min = 64.dp).clip(RoundedCornerShape(20.dp)).background(if (focused) Tone.Blanco else Tone.Fondo)
                    .border(2.dp, if (focused) Tone.Magenta else Color.Transparent, RoundedCornerShape(20.dp)).padding(start = 16.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(icon, Tone.Gris, 30.dp)
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f), Alignment.CenterStart) {
                    if (value.isEmpty() && already != null) Text(already, style = Type.Head)
                    if (value.isEmpty() && already == null) Text(label, style = Type.Body, color = Tone.Gris)
                    inner()
                }
                trailing()
            }
        },
    )
}
