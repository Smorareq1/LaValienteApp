package gt.lavaliente.app.ui.kit

import android.os.SystemClock
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gt.lavaliente.app.R
import gt.lavaliente.app.ui.icons.FIGURES
import gt.lavaliente.app.ui.theme.Tone
import gt.lavaliente.app.ui.theme.Type
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

/** El margen de toda la app. */
val Gutter = 18.dp
val Soft = RoundedCornerShape(18.dp)
val Softer = RoundedCornerShape(24.dp)

/** Un dibujo a color se pinta tal cual; un icono de un tono toma [tint]. */
@Composable
fun Glyph(@DrawableRes icon: Int, tint: Color, size: Dp = 28.dp, label: String? = null, modifier: Modifier = Modifier) {
    if (icon in FIGURES) {
        Image(painterResource(icon), label, modifier.size(size))
    } else {
        Icon(painterResource(icon), label, modifier.size(size), tint)
    }
}

/** Los dibujos llevan detalle y piden un poco más de lugar que una flecha. */
private fun roomy(@DrawableRes icon: Int, plain: Dp): Dp = if (icon in FIGURES) plain * 1.2f else plain

/** Sombra ancha y muy tenue: despega el bloque del fondo sin dibujarle un borde. */
fun Modifier.lifted(shape: Shape, height: Dp = 10.dp): Modifier =
    shadow(height, shape, ambientColor = SHADE, spotColor = SHADE)

private val SHADE = Color(0x4D3B2A4A)

/** Si lo que se pinta está encima de un bloque blanco: ahí un botón blanco no se vería. */
val LocalOnCard = staticCompositionLocalOf { false }

/** Lo que le falta a una línea para empezar donde empieza el texto. */
private val LocalMargin = staticCompositionLocalOf { 16.dp }

/** La cara de lo que no tiene color propio: siempre distinta de lo que tiene debajo. */
val plainFace: Color @Composable @ReadOnlyComposable get() = if (LocalOnCard.current) Tone.Fondo else Tone.Blanco

/** Todo bloque que se toca: cede un poco bajo el dedo y vuelve. */
@Composable
fun Tile(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fill: Color = plainFace,
    shape: Shape = Soft,
    border: BorderStroke? = null,
    lift: Dp = 0.dp,
    enabled: Boolean = true,
    role: Role = Role.Button,
    selected: Boolean? = null,
    label: String? = null,
    haptic: HapticFeedbackType? = HapticFeedbackType.SegmentTick,
    align: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val give = animateFloatAsState(if (pressed) 0.97f else 1f, spring(stiffness = 900f), label = "ceder")
    val face by animateColorAsState(fill, label = "cara")
    val press = {
        if (haptic != null) haptics.performHapticFeedback(haptic)
        onClick()
    }
    Box(
        modifier
            .graphicsLayer {
                scaleX = give.value
                scaleY = give.value
            }
            .then(if (lift > 0.dp) Modifier.lifted(shape, lift) else Modifier)
            .clip(shape)
            .background(face)
            .then(if (border != null) Modifier.border(border, shape) else Modifier)
            .then(
                if (selected == null) {
                    Modifier.clickable(source, ripple(), enabled, label, role) { press() }
                } else {
                    Modifier.selectable(selected, source, ripple(), enabled, role) { press() }
                },
            ),
        contentAlignment = align,
        content = content,
    )
}

/** Una pantalla: arriba qué es y cómo volver, abajo lo que sigue. */
@Composable
fun Page(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    /** Lo que va arriba en lugar del título de siempre. */
    top: (@Composable () -> Unit)? = null,
    /** Con el teclado abierto en un teléfono chico: lo de abajo se aprieta. */
    tight: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxSize().background(Tone.Fondo).statusBarsPadding().imePadding()) {
        if (top != null) top() else Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = if (onBack == null) Gutter else 6.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconAction(R.drawable.ic_arrow_back, "Volver", Tone.Tinta, onBack)
                Spacer(Modifier.width(4.dp))
            }
            Text(title, Modifier.weight(1f).semantics { heading() }, style = Type.Title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            trailing()
        }
        Column(Modifier.weight(1f).fillMaxWidth(), content = content)
        if (bottom != null) {
            BottomBar {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = if (tight) 8.dp else 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = bottom,
                )
            }
        }
    }
}

/**
 * Hasta dónde llega lo fijo de abajo.
 *
 * Los avisos se paran encima de eso y flotan: si empujaran la pantalla, los
 * botones se moverían justo cuando alguien va a tocarlos.
 */
class Floor {
    class Bar { var height by mutableIntStateOf(0) }

    val bars = mutableStateListOf<Bar>()
    val height: Int get() = bars.lastOrNull()?.height ?: 0
}

val LocalFloor = staticCompositionLocalOf { Floor() }

/** Lo que vive abajo de la pantalla: un bloque blanco con las esquinas de arriba redondas. */
@Composable
fun BottomBar(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val floor = LocalFloor.current
    val bar = remember { Floor.Bar() }
    DisposableEffect(floor) {
        floor.bars += bar
        onDispose { floor.bars -= bar }
    }
    val placed = Modifier.onGloballyPositioned { bar.height = it.findRootCoordinates().size.height - it.positionInRoot().y.roundToInt() }
    Box(modifier.then(placed).fillMaxWidth().lifted(TOP, 16.dp).background(Tone.Blanco, TOP).navigationBarsPadding()) {
        CompositionLocalProvider(LocalOnCard provides true, content = content)
    }
}

private val TOP = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)

@Composable
fun IconAction(@DrawableRes icon: Int, label: String, tint: Color = Tone.Tinta, onClick: () -> Unit) {
    Box(
        Modifier.size(54.dp).padding(3.dp).clip(CircleShape).background(plainFace)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Glyph(icon, tint, roomy(icon, 28.dp)) }
}

private var lastPress = 0L

/**
 * Un doble toque cuenta como uno.
 *
 * Al guardar, la lista se corre y el siguiente queda bajo el mismo dedo: el
 * segundo toque le movería la ropa a otra persona.
 */
private fun calmly(action: () -> Unit) {
    val now = SystemClock.uptimeMillis()
    if (now - lastPress < 450) return
    lastPress = now
    action()
}

/** El botón de lo que sigue. Uno por pantalla, siempre abajo, siempre dice qué hace. */
@Composable
fun BigButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Tone.Magenta,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    busy: Boolean = false,
    height: Dp = 64.dp,
) {
    Tile(
        { calmly(onClick) }, modifier.fillMaxWidth().heightIn(min = height), if (enabled) color else Tone.GrisSoft, Soft,
        enabled = enabled && !busy, haptic = HapticFeedbackType.Confirm,
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val ink = if (enabled) Tone.Blanco else Tone.Gris
            if (busy) {
                CircularProgressIndicator(Modifier.size(24.dp), color = ink, strokeWidth = 2.5.dp)
                Spacer(Modifier.width(12.dp))
            } else if (icon != null) {
                Glyph(icon, ink, 24.dp)
                Spacer(Modifier.width(10.dp))
            }
            Text(text, style = Type.Button, color = ink, textAlign = TextAlign.Center)
        }
    }
}

/** La otra opción: se ve, pero no compite con la principal. */
@Composable
fun QuietButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Tone.Tinta,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    fill: Color? = null,
) {
    val plain = color == Tone.Tinta || color == Tone.Gris
    Tile({ calmly(onClick) }, modifier.heightIn(min = 54.dp), if (!enabled) Tone.GrisSoft else fill ?: if (plain) plainFace else Tone.soft(color), Soft, enabled = enabled) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Glyph(icon, color, roomy(icon, 24.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, style = Type.Strong, color = if (enabled) color else Tone.Gris, textAlign = TextAlign.Center)
        }
    }
}

/** Un bloque blanco con lo que va junto. Con [onClick], todo él es un botón. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(0.dp),
    fill: Color = Tone.Blanco,
    border: BorderStroke? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val margin = if (padding.calculateTopPadding() + padding.calculateLeftPadding(LayoutDirection.Ltr) > 0.dp) 0.dp else 16.dp
    CompositionLocalProvider(LocalOnCard provides (fill == Tone.Blanco), LocalMargin provides margin) {
        if (onClick != null) {
            Tile(onClick, modifier.fillMaxWidth(), fill, Softer, border, align = Alignment.TopStart) {
                Column(Modifier.fillMaxWidth().padding(padding), content = content)
            }
        } else {
            Column(
                modifier.fillMaxWidth().clip(Softer).background(fill).then(if (border != null) Modifier.border(border, Softer) else Modifier).padding(padding),
                content = content,
            )
        }
    }
}

@Composable
fun Rule(modifier: Modifier = Modifier) = HorizontalDivider(modifier.padding(horizontal = LocalMargin.current), thickness = 1.dp, color = Tone.Linea)

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).semantics { heading() }, style = Type.Head)
        trailing()
    }
}

/** El dibujo en su cuadrito: igual en toda la app. */
@Composable
fun IconChip(@DrawableRes icon: Int, soft: Color = Tone.Fondo, size: Dp = 48.dp, tint: Color = Tone.Tinta) =
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.32f)).background(soft), Alignment.Center) { Glyph(icon, tint, size * 0.6f) }

/** Un renglón que lleva a otra parte. */
@Composable
fun LinkRow(
    @DrawableRes icon: Int,
    title: String,
    onClick: () -> Unit,
    detail: String? = null,
    soft: Color = Tone.Fondo,
    value: String? = null,
    valueColor: Color = Tone.Tinta,
) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 72.dp)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconChip(icon, soft)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.Strong)
            if (detail != null) Text(detail, style = Type.Small, color = Tone.Gris)
        }
        if (value != null) Text(value, Modifier.padding(start = 8.dp), style = Type.Strong, color = valueColor)
        Glyph(R.drawable.ic_chevron_right, Tone.Gris, 26.dp)
    }
}

/** Elegir una cosa entre pocas, con el dedo y sin menús. */
@Composable
fun <T> Segments(options: List<T>, selected: T?, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier, icon: ((T) -> Int)? = null) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        options.forEach { option ->
            Choice(label(option), option == selected, { onSelect(option) }, Modifier.weight(1f), icon?.invoke(option))
        }
    }
}

@Composable
fun Choice(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    detail: String? = null,
    minHeight: Dp = 60.dp,
) {
    Tile(
        onClick, modifier.heightIn(min = minHeight), if (selected) Tone.MagentaSoft else plainFace, Soft,
        border = if (selected) BorderStroke(2.dp, Tone.Magenta) else null, role = Role.RadioButton, selected = selected,
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Glyph(icon, if (selected) Tone.Magenta else Tone.Tinta, roomy(icon, 24.dp))
                Spacer(Modifier.width(8.dp))
            }
            Column(Modifier.weight(1f, fill = false), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(text, style = Type.Strong, color = if (selected) Tone.Magenta else Tone.Tinta, textAlign = TextAlign.Center)
                if (detail != null) Text(detail, style = Type.Small, color = if (selected) Tone.Magenta else Tone.Gris, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    keyboard: KeyboardType = KeyboardType.Text,
    capitalize: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    action: ImeAction = ImeAction.Next,
    onAction: (() -> Unit)? = null,
    error: String? = null,
    single: Boolean = true,
    transform: VisualTransformation = VisualTransformation.None,
    focus: FocusRequester? = null,
    /** El teclado sale solo si todavía no hay nada escrito: es lo primero que toca hacer. */
    eager: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val own = remember { FocusRequester() }
    val target = focus ?: own
    if (eager) LaunchedEffect(Unit) { if (value.isEmpty()) runCatching { target.requestFocus() } }
    // Con el texto solo, el cursor nace al principio: para corregir un nombre había que
    // tocar otra vez el final. Así nace donde se sigue escribiendo.
    var state by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    var told by remember(value) { mutableStateOf(value) }
    Column(modifier.fillMaxWidth()) {
        Text(label, Modifier.padding(bottom = 6.dp), style = Type.Strong)
        OutlinedTextField(
            value = state.copy(text = value),
            onValueChange = { new ->
                state = new
                if (told != new.text) {
                    told = new.text
                    onChange(new.text)
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 62.dp).focusRequester(target)
                .semantics { contentDescription = label },
            textStyle = Type.Head,
            placeholder = { Text(placeholder, style = Type.Body, color = Tone.Gris) },
            isError = error != null,
            singleLine = single,
            minLines = if (single) 1 else 2,
            visualTransformation = transform,
            keyboardOptions = KeyboardOptions(capitalization = capitalize, keyboardType = keyboard, imeAction = action),
            keyboardActions = if (onAction != null) KeyboardActions(onAny = { onAction() }) else KeyboardActions.Default,
            trailingIcon = trailing,
            shape = Soft,
            colors = fieldColors(),
        )
        AnimatedVisibility(error != null) {
            Text(error.orEmpty(), Modifier.padding(top = 6.dp), style = Type.Small, color = Tone.Rojo)
        }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Tone.Blanco,
    unfocusedContainerColor = Tone.Blanco,
    errorContainerColor = Tone.Blanco,
    unfocusedBorderColor = Tone.Linea,
    focusedBorderColor = Tone.Magenta,
    cursorColor = Tone.Magenta,
)

@Composable
fun SearchBox(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, focus: FocusRequester? = null, number: Boolean = false) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.fillMaxWidth().heightIn(min = 62.dp).let { if (focus != null) it.focusRequester(focus) else it },
        textStyle = Type.Head,
        placeholder = { Text(placeholder, style = Type.Body, color = Tone.Gris, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Glyph(R.drawable.ic_search, Tone.Gris, 26.dp) },
        trailingIcon = if (value.isEmpty()) null else ({ IconAction(R.drawable.ic_close, "Borrar lo escrito", Tone.Gris) { onChange("") } }),
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Words,
            keyboardType = if (number) KeyboardType.Number else KeyboardType.Text,
            imeAction = ImeAction.Search,
            autoCorrectEnabled = false,
        ),
        shape = Soft,
        colors = fieldColors(),
    )
}

/** Un aviso que se queda a la vista porque importa. */
@Composable
fun Note(text: String, modifier: Modifier = Modifier, @DrawableRes icon: Int = R.drawable.f_info, color: Color = Tone.Ambar, soft: Color = Tone.AmbarSoft, action: (@Composable () -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().clip(Softer).background(soft).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(icon, color, roomy(icon, 28.dp))
        Spacer(Modifier.width(12.dp))
        Text(text, Modifier.weight(1f), style = Type.Small.copy(color = Tone.Tinta))
        if (action != null) {
            Spacer(Modifier.width(8.dp))
            action()
        }
    }
}

/** No hay nada: se dice qué quiere decir eso y qué se puede hacer. */
@Composable
fun Empty(@DrawableRes icon: Int, title: String, detail: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        IconChip(icon, Tone.Blanco, 92.dp)
        Spacer(Modifier.height(4.dp))
        Text(title, style = Type.Head, textAlign = TextAlign.Center)
        Text(detail, style = Type.Body, color = Tone.Gris, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(4.dp))
            action()
        }
    }
}

/** Esperar es ver el agua moverse. */
@Composable
fun Loading(modifier: Modifier = Modifier) {
    // Casi todo está en el teléfono y aparece en un parpadeo: la lavadora sale solo si de verdad hay que esperar.
    var late by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(300)
        late = true
    }
    Box(modifier.fillMaxWidth().padding(44.dp).heightIn(min = 64.dp).semantics { contentDescription = "Cargando" }, Alignment.Center) {
        if (late) Washer(size = 64.dp)
    }
}

/**
 * Una hoja desde abajo, al alcance del pulgar.
 *
 * Arriba, el agua de la marca con la pregunta en grande; debajo, en blanco, con
 * qué se contesta. Con [icon], la pregunta trae su dibujo en la puerta de la lavadora.
 */
@Composable
fun Sheet(title: String, onClose: () -> Unit, color: Color = Tone.Magenta, @DrawableRes icon: Int? = null, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Tone.Blanco,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        dragHandle = null,
    ) {
        Box(Modifier.fillMaxWidth().background(color)) {
            Water(Modifier.matchParentSize(), deeper(color), level = 0.74f)
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.padding(top = 9.dp).size(40.dp, 5.dp).clip(CircleShape).background(Tone.Blanco.copy(alpha = 0.55f)))
                Row(
                    Modifier.fillMaxWidth().padding(start = Gutter + 2.dp, end = Gutter, top = 9.dp, bottom = if (icon == null) 11.dp else 15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(title, Modifier.weight(1f).semantics { heading() }, style = Type.Title, color = Tone.Blanco)
                    if (icon != null) {
                        Spacer(Modifier.width(14.dp))
                        Door(icon)
                    }
                }
                // Lo blanco sube con las esquinas redondas por encima del agua.
                Box(Modifier.fillMaxWidth().height(20.dp).background(Tone.Blanco, RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)))
            }
        }
        Column(
            Modifier.fillMaxWidth().background(Tone.Blanco).padding(horizontal = Gutter).padding(bottom = 18.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CompositionLocalProvider(LocalOnCard provides true) { content() }
        }
    }
}

/** La puerta de la lavadora, con un dibujo adentro. */
@Composable
fun Door(@DrawableRes icon: Int, modifier: Modifier = Modifier, size: Dp = 76.dp, glass: Color = Tone.Blanco, rim: Color = Tone.Blanco.copy(alpha = 0.45f)) = Box(
    modifier.size(size).border(1.5.dp, rim, CircleShape).padding(size * 0.09f).clip(CircleShape).background(glass),
    Alignment.Center,
) { Glyph(icon, Tone.Magenta, size * 0.5f) }

/** Una pregunta con sus dos respuestas escritas, nunca "Sí / No" a secas. */
@Composable
fun Ask(
    title: String,
    detail: String?,
    yes: String,
    onYes: () -> Unit,
    onClose: () -> Unit,
    no: String = "Mejor no",
    color: Color = Tone.Rojo,
    @DrawableRes icon: Int = R.drawable.f_basura,
) {
    Sheet(title, onClose, color, icon) {
        if (detail != null) Text(detail, Modifier.padding(horizontal = 2.dp), style = Type.Body)
        BigButton(yes, { onClose(); onYes() }, color = color)
        QuietButton(no, onClose, Modifier.fillMaxWidth())
    }
}

/** Menos y más, con el número grande en medio. */
@Composable
fun Stepper(
    value: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    min: Int = 0,
    max: Int = 99,
    text: String = "$value",
    onType: (() -> Unit)? = null,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        RoundKey(R.drawable.ic_remove, "Quitar uno", value > min) { onChange(value - 1) }
        Text(
            text,
            Modifier.widthIn(min = 48.dp).then(
                if (onType == null) Modifier else Modifier.clip(Soft).clickable(role = Role.Button, onClickLabel = "Escribir cuántos", onClick = onType).padding(vertical = 8.dp),
            ),
            style = Type.Title, textAlign = TextAlign.Center,
        )
        RoundKey(R.drawable.ic_add, "Agregar uno", value < max) { onChange(value + 1) }
    }
}

@Composable
fun RoundKey(@DrawableRes icon: Int, label: String, enabled: Boolean = true, size: Dp = 50.dp, onClick: () -> Unit) {
    Tile(
        onClick, Modifier.size(size).semantics { contentDescription = label }, if (enabled) Tone.MagentaSoft else Tone.GrisSoft, CircleShape,
        enabled = enabled, label = label,
    ) { Glyph(icon, if (enabled) Tone.Magenta else Tone.Linea, 26.dp) }
}

@Composable
fun Pill(text: String, color: Color, soft: Color, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null) {
    Row(
        modifier.clip(CircleShape).background(soft).padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Glyph(icon, color, 17.dp)
            Spacer(Modifier.width(5.dp))
        }
        Text(text, style = Type.Small, color = color, maxLines = 1)
    }
}

/**
 * El lugar por donde iba una lista, para seguir ahí al volver de un detalle.
 *
 * Mientras los datos llegan ([ready] en falso) la lista está vacía y perdería el
 * lugar; en ese momento usa otro, y el guardado queda intacto.
 */
@Composable
fun rememberSpot(ready: Boolean, vararg keys: Any?): LazyListState {
    val waiting = remember { LazyListState() }
    val spot = rememberSaveable(*keys, saver = LazyListState.Saver) { LazyListState() }
    return if (ready) spot else waiting
}

/**
 * El lugar de una lista que se filtra escribiendo: con cada letra empieza desde arriba.
 *
 * Si no, la lista sigue a quien estaba primero y los que quedan antes no se ven.
 */
@Composable
fun rememberTop(text: String): LazyListState = rememberSaveable(text, saver = LazyListState.Saver) { LazyListState() }

/** Un dato solo, en su propio bloque: qué es, en pequeño, y cuánto, en grande. */
@Composable
fun Fact(label: String, value: String, color: Color = Tone.Tinta, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Panel(modifier.fillMaxHeight(), PaddingValues(horizontal = 16.dp, vertical = 14.dp), onClick = onClick) {
        Text(label, style = Type.Small, color = Tone.Gris)
        Text(value, Modifier.padding(top = 4.dp), style = Type.Big, color = color, maxLines = 1, autoSize = TextAutoSize.StepBased(16.sp, Type.Big.fontSize, 1.sp))
    }
}

/** Dos columnas: qué es y cuánto. */
@Composable
fun Amount(label: String, value: String, modifier: Modifier = Modifier, strong: Boolean = false, color: Color = Tone.Tinta) {
    Row(modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f).padding(end = 12.dp), style = if (strong) Type.Head else Type.Body)
        Text(value, style = if (strong) Type.Head else Type.Strong, color = color, textAlign = TextAlign.End)
    }
}
