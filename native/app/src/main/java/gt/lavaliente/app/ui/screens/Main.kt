package gt.lavaliente.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import gt.lavaliente.app.R
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.friendly
import gt.lavaliente.app.core.long
import gt.lavaliente.app.core.plural
import gt.lavaliente.app.core.quetzales
import gt.lavaliente.app.data.db.Stage
import gt.lavaliente.app.data.db.Ticket
import gt.lavaliente.app.data.sync.Trouble
import gt.lavaliente.app.ui.LocalAccess
import gt.lavaliente.app.ui.LocalContainer
import gt.lavaliente.app.ui.LocalCore
import gt.lavaliente.app.ui.LocalNav
import gt.lavaliente.app.ui.LocalToday
import gt.lavaliente.app.ui.kit.BottomBar
import gt.lavaliente.app.ui.kit.Door
import gt.lavaliente.app.ui.kit.Empty
import gt.lavaliente.app.ui.kit.Glyph
import gt.lavaliente.app.ui.kit.Gutter
import gt.lavaliente.app.ui.kit.IconChip
import gt.lavaliente.app.ui.kit.Loading
import gt.lavaliente.app.ui.kit.Note
import gt.lavaliente.app.ui.kit.Panel
import gt.lavaliente.app.ui.kit.QuietButton
import gt.lavaliente.app.ui.kit.SectionTitle
import gt.lavaliente.app.ui.kit.Soft
import gt.lavaliente.app.ui.kit.Tile
import gt.lavaliente.app.ui.kit.Water
import gt.lavaliente.app.ui.kit.color
import gt.lavaliente.app.ui.live
import gt.lavaliente.app.ui.theme.Tone
import gt.lavaliente.app.ui.theme.Type

private enum class Tab(val label: String, val icon: Int) {
    HOME("Inicio", R.drawable.ic_home),
    CLOTHES("Ropa", R.drawable.ic_local_laundry_service),
    CASH("Caja", R.drawable.ic_payments),
    MORE("Más", R.drawable.ic_apps),
}

@Composable
fun MainScreen() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // Inicio siempre abre desde arriba, con los dos botones grandes a la vista.
    var home by rememberSaveable { mutableIntStateOf(0) }
    var stage by rememberSaveable { mutableStateOf(Stage.RECEIVED) }
    val holder = rememberSaveableStateHolder()
    androidx.activity.compose.BackHandler(tab != 0) { home++; tab = 0 }
    Column(Modifier.fillMaxSize().background(Tone.Fondo)) {
        Box(Modifier.weight(1f)) {
            holder.SaveableStateProvider(if (tab == 0) "inicio-$home" else "$tab") {
                when (Tab.entries[tab]) {
                    Tab.HOME -> HomeTab({ stage = it; tab = Tab.CLOTHES.ordinal }, { tab = Tab.CASH.ordinal })
                    Tab.CLOTHES -> ClothesTab(stage) { stage = it }
                    Tab.CASH -> CashTab()
                    Tab.MORE -> MoreTab()
                }
            }
        }
        BottomBar {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)) {
                Tab.entries.forEachIndexed { index, item ->
                    val selected = index == tab
                    val color by animateColorAsState(if (selected) Tone.Magenta else Tone.Gris, label = "pestaña")
                    Column(
                        Modifier.weight(1f).clip(Soft).selectable(selected, role = Role.Tab) { if (index == 0) home++; tab = index }.padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.size(60.dp, 34.dp).clip(CircleShape).background(if (selected) Tone.MagentaSoft else Color.Transparent), Alignment.Center,
                        ) { Glyph(item.icon, color, 26.dp) }
                        Text(item.label, Modifier.padding(top = 2.dp), style = Type.Small, color = color)
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeTab(onClothes: (Stage) -> Unit, onCash: () -> Unit) {
    val core = LocalCore.current
    val nav = LocalNav.current
    val access = LocalAccess.current
    val open by core.tickets.open.live(core.tickets.open.value)
    val outbox by core.db.outbox().all().live(emptyList())
    val status by core.sync.status.live(core.sync.status.value)
    val today = LocalToday.current
    val drawer = remember(today) { core.till.day(today) }.live(core.till.latest).value?.takeIf { it.day == today }?.totals?.drawer
    val forgotten by remember(today) { core.till.forgottenDay() }.live(core.till.latestForgotten)
    val ready = open.orEmpty().filter { it.stage == Stage.READY }.sortedBy { it.order.orderDate }
    val working = open.orEmpty().filter { it.stage != Stage.READY }
    val stuck = outbox.count { it.state == "stuck" }
    // El aviso de versión nueva sale al llegar a Inicio o al volver a la app, y no a media
    // lectura: empujaría la lista.
    val updates = LocalContainer.current.updates
    var release by remember { mutableStateOf(updates.available.value) }
    LifecycleResumeEffect(updates) {
        release = updates.available.value
        onPauseOrDispose {}
    }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = Gutter, end = Gutter, top = 10.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.logo), "La Valiente", Modifier.height(48.dp))
                Spacer(Modifier.weight(1f))
                // Con algo por decidir no se dice «Al día»: el aviso de abajo manda.
                if (stuck == 0 || outbox.size > stuck || status.trouble != null) SyncBadge(status.trouble, outbox.size - stuck) { nav.open(PendingRoute) }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(Soft).background(Tone.Blanco)
                    .clickable(role = Role.Button, onClickLabel = "Buscar") { nav.open(FindRoute()) }.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(R.drawable.ic_search, Tone.Gris, 26.dp)
                Spacer(Modifier.width(12.dp))
                Text("Buscar nombre o número de boleta", style = Type.Body, color = Tone.Gris)
            }
        }
        item {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (access.can("orders.create")) {
                    Giant("Recibir\nropa", R.drawable.g_mixtos, Modifier.weight(1f), strong = true) { nav.open(ReceiveRoute()) }
                }
                if (access.can("orders.deliver")) {
                    Giant("Entregar\nropa", R.drawable.f_bolsa, Modifier.weight(1f), strong = false) { nav.open(DeliverRoute) }
                }
            }
        }
        item {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                InShop(open.orEmpty(), Modifier.weight(1.75f), onClothes)
                Panel(Modifier.weight(1f).fillMaxHeight(), PaddingValues(14.dp), onClick = onCash) {
                    Text("En el cajón", style = Type.Small, color = Tone.Gris, maxLines = 1, autoSize = TextAutoSize.StepBased(9.sp, Type.Small.fontSize, 0.5.sp))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        drawer?.quetzales() ?: " ", style = Type.Big, maxLines = 1,
                        autoSize = TextAutoSize.StepBased(16.sp, Type.Big.fontSize, 1.sp),
                    )
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (access.can("expenses.create")) {
                    QuietButton("Anotar gasto", { nav.open(ExpenseRoute()) }, Modifier.weight(1f).heightIn(min = 60.dp), icon = R.drawable.f_gasto)
                }
                if (access.can("supply_sales.create")) {
                    QuietButton("Vender", { nav.open(SellRoute) }, Modifier.weight(1f).heightIn(min = 60.dp), icon = R.drawable.f_jabon)
                }
            }
        }
        if (stuck > 0) {
            item {
                Note(
                    if (stuck == 1) "Hay 1 cosa que necesita tu decisión." else "Hay $stuck cosas que necesitan tu decisión.",
                    icon = R.drawable.f_error, color = Tone.Rojo, soft = Tone.RojoSoft,
                    modifier = Modifier.clickable { nav.open(PendingRoute) },
                    action = { Glyph(R.drawable.ic_chevron_right, Tone.Rojo) },
                )
            }
        }
        release?.let { item { UpdateNote(it) } }
        val late = forgotten
        if (late != null && access.can("daily_close.close")) {
            item {
                Note(
                    "Falta cerrar la caja del ${late.long()}.",
                    icon = R.drawable.f_candado_abierto,
                    modifier = Modifier.clickable { nav.open(CloseRoute(late.toString())) },
                    action = { Glyph(R.drawable.ic_chevron_right, Tone.Ambar) },
                )
            }
        }
        if (open == null) {
            item { Loading() }
        } else {
            if (ready.isNotEmpty()) {
                item { SectionTitle("Lista para entregar", trailing = { Text("${ready.size}", style = Type.Head, color = Tone.Verde) }) }
                items(ready.take(30), key = { it.id }) { TicketRow(it, today, { nav.open(HandRoute(it.id)) }, Modifier.animateItem()) }
            }
            if (working.isNotEmpty()) {
                item { SectionTitle("Falta lavar", trailing = { Text("${working.size}", style = Type.Head, color = Tone.Gris) }) }
                val urgent = core.catalog.data.value.services.firstOrNull { it.code == gt.lavaliente.app.domain.URGENT }?.id
                items(working.sortedWith(workOrder(urgent)).take(if (ready.size > 8) 4 else 12), key = { it.id }) {
                    TicketRow(it, today, { nav.open(TicketRoute(it.id)) }, Modifier.animateItem())
                }
            }
            if (ready.isEmpty() && working.isEmpty()) {
                item {
                    Empty(R.drawable.f_lavadora, "No hay ropa pendiente", "Cuando recibás ropa va a aparecer aquí, hasta que se entregue.")
                }
            }
        }
    }
}

@Composable
private fun SyncBadge(trouble: Trouble?, waiting: Int, onClick: () -> Unit) {
    val (icon, text, color) = when {
        trouble == Trouble.OFFLINE -> Triple(R.drawable.ic_cloud_off, if (waiting > 0) "Sin señal, $waiting por subir" else "Sin señal", Tone.Ambar)
        trouble != null -> Triple(R.drawable.ic_warning, "Sin conexión al sistema", Tone.Ambar)
        waiting > 0 -> Triple(R.drawable.ic_sync, "Subiendo $waiting", Tone.Cielo)
        else -> Triple(R.drawable.ic_cloud_done, "Al día", Tone.Verde)
    }
    Row(
        Modifier.clip(CircleShape).background(Tone.Blanco).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(icon, color, 20.dp)
        Spacer(Modifier.width(7.dp))
        Text(text, style = Type.Small, color = color)
    }
}

/**
 * Los dos botones de todo el día: la ropa que entra y la que sale. El fucsia va en
 * el que se usa primero.
 */
@Composable
private fun Giant(text: String, icon: Int, modifier: Modifier = Modifier, strong: Boolean, onClick: () -> Unit) {
    Tile(
        onClick, modifier.heightIn(min = 184.dp).fillMaxHeight(), if (strong) Tone.Magenta else Tone.Blanco, RoundedCornerShape(30.dp), lift = 14.dp,
        haptic = HapticFeedbackType.Confirm, align = Alignment.TopStart,
    ) {
        if (strong) {
            Water(Modifier.matchParentSize(), level = 0.5f, bubbles = 7)
        } else {
            Water(Modifier.matchParentSize(), Tone.MagentaSoft, Tone.Magenta.copy(alpha = 0.7f), level = 0.5f, bubbles = 6)
        }
        Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
            if (strong) {
                Door(icon, Modifier.align(Alignment.End), 94.dp)
            } else {
                Door(icon, Modifier.align(Alignment.End), 94.dp, rim = Tone.Magenta.copy(alpha = 0.28f))
            }
            Text(text, Modifier.padding(start = 6.dp, top = 4.dp, bottom = 4.dp), style = Type.Title, color = if (strong) Tone.Blanco else Tone.Tinta)
        }
    }
}

/** Cuánta ropa hay y en qué va. Tocar un número lleva a esa lista. */
@Composable
private fun InShop(open: List<Ticket>, modifier: Modifier, onStage: (Stage) -> Unit) {
    val counts = open.groupingBy { it.stage }.eachCount()
    val stages = listOf(Stage.RECEIVED, Stage.WASHING, Stage.READY)
    // Las tres palabras del mismo tamaño y los tres números a la misma altura, también con la letra grande.
    val density = LocalDensity.current
    val label = Type.Small.copy(fontSize = Type.Small.fontSize * (0.93f * minOf(1f, 1.05f / density.fontScale)))
    val line = with(density) { Type.Small.lineHeight.toDp() }
    Panel(modifier, PaddingValues(vertical = 6.dp, horizontal = 4.dp)) {
        Row(Modifier.fillMaxWidth()) {
            stages.forEach { stage ->
                Column(
                    Modifier.weight(1f).clip(Soft).clickable(role = Role.Button, onClickLabel = "Ver") { onStage(stage) }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.height(line).padding(horizontal = 3.dp), Alignment.Center) {
                        Text(stage.plural, style = label, color = Tone.Gris, maxLines = 1, autoSize = TextAutoSize.StepBased(9.sp, label.fontSize, 0.5.sp))
                    }
                    Text("${counts[stage] ?: 0}", Modifier.padding(top = 8.dp), style = Type.Big, color = stage.color)
                }
            }
        }
        // De un vistazo: qué tanto falta y qué tanto está listo.
        Row(
            Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 8.dp).height(6.dp).clip(CircleShape).background(Tone.Fondo),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            stages.forEach { stage ->
                val count = counts[stage] ?: 0
                if (count > 0) Box(Modifier.weight(count.toFloat()).fillMaxHeight().background(stage.bar))
            }
        }
    }
}

private val Stage.bar: Color get() = when (this) {
    Stage.WASHING -> Color(0xFF7DB9DA)
    Stage.READY -> Color(0xFF6DBF98)
    else -> Color(0xFFC9C3D3)
}

fun piecesLabel(count: Int): String = plural(count, "prenda")
fun dayLabel(iso: String): String = Days.parse(iso).friendly()
