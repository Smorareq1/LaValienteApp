package gt.lavaliente.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import gt.lavaliente.app.BuildConfig
import gt.lavaliente.app.R
import gt.lavaliente.app.core.Days
import gt.lavaliente.app.core.capitalized
import gt.lavaliente.app.core.friendly
import gt.lavaliente.app.core.plural
import gt.lavaliente.app.core.quetzales
import gt.lavaliente.app.core.since
import gt.lavaliente.app.data.db.Method
import gt.lavaliente.app.data.db.Outbox
import gt.lavaliente.app.data.net.spanishReason
import gt.lavaliente.app.data.sync.Trouble
import gt.lavaliente.app.ui.LocalAccess
import gt.lavaliente.app.ui.LocalContainer
import gt.lavaliente.app.ui.LocalCore
import gt.lavaliente.app.ui.LocalNav
import gt.lavaliente.app.ui.LocalToday
import gt.lavaliente.app.ui.kit.Amount
import gt.lavaliente.app.ui.kit.Ask
import gt.lavaliente.app.ui.kit.BigButton
import gt.lavaliente.app.ui.kit.Empty
import gt.lavaliente.app.ui.kit.Gutter
import gt.lavaliente.app.ui.kit.IconChip
import gt.lavaliente.app.ui.kit.LinkRow
import gt.lavaliente.app.ui.kit.LocalNotices
import gt.lavaliente.app.ui.kit.Note
import gt.lavaliente.app.ui.kit.Page
import gt.lavaliente.app.ui.kit.Panel
import gt.lavaliente.app.ui.kit.QuietButton
import gt.lavaliente.app.ui.kit.Rule
import gt.lavaliente.app.ui.kit.SectionTitle
import gt.lavaliente.app.ui.live
import gt.lavaliente.app.ui.theme.Tone
import gt.lavaliente.app.ui.theme.Type

private class MoreItem(val icon: Int, val title: String, val detail: String, val allowed: Boolean, val value: String? = null, val route: Any)

/** Todo lo demás, agrupado por lo que alguien quiere resolver. */
@Composable
fun MoreTab() {
    val core = LocalCore.current
    val nav = LocalNav.current
    val access = LocalAccess.current
    val open by core.tickets.open.live(core.tickets.open.value)
    val owing by remember { core.tickets.owing() }.live(emptyList())
    val pending by remember { core.till.pendingExpenses() }.live(emptyList())
    val today = LocalToday.current
    val forgotten = open.orEmpty().count { it.age(today) >= FORGOTTEN_DAYS }
    val groups = listOf(
        "Clientes" to listOf(
            MoreItem(R.drawable.f_clientes, "Clientes", "Buscar, corregir, ver su historial", access.can("customers.read"), null, CustomersRoute),
            MoreItem(R.drawable.f_cuenta, "Quién debe", "Se llevó la ropa y falta que pague", access.can("orders.read"), owing.sumOf { it.balance }.takeIf { it > 0 }?.quetzales(), DebtsRoute),
            MoreItem(R.drawable.f_olvidada, "Ropa olvidada", "Nadie ha venido por ella", access.can("orders.read"), forgotten.takeIf { it > 0 }?.toString(), ForgottenRoute),
        ),
        "La lavandería" to listOf(
            MoreItem(R.drawable.f_personal, "Personal", "Quién llegó, quién se fue, horas extra", access.can("staff.read"), null, StaffRoute),
            MoreItem(R.drawable.f_insumos, "Insumos", "Cuánto queda de cada cosa", access.can("inventory.read"), null, ShelfRoute),
            MoreItem(R.drawable.f_gasto, "Gastos sin pagar", "Lo que se quedó debiendo", access.can("expenses.read") && pending.isNotEmpty(), pending.sumOf { it.amount }.quetzales(), UnpaidRoute),
        ),
        "El negocio" to listOf(
            MoreItem(R.drawable.f_grafica, "Cómo vamos", "Cuánto entró y cuánto quedó", access.can("daily_close.read"), null, ReportsRoute),
            MoreItem(R.drawable.f_candado, "Cierres", "Los días que ya se cerraron", access.can("daily_close.read"), null, ClosuresRoute),
        ),
        "Configurar" to listOf(
            MoreItem(R.drawable.f_etiqueta, "Servicios y precios", "Cuánto se cobra por cada cosa", access.can("catalog.manage"), null, ServicesRoute),
            MoreItem(R.drawable.f_doblada, "Prendas", "Las que salen al recibir ropa", access.can("catalog.manage"), null, GarmentsRoute),
            MoreItem(R.drawable.f_promo, "Promociones", "Descuentos con nombre y fecha", access.can("promotions.manage"), null, PromotionsRoute),
            MoreItem(R.drawable.f_gasto, "Tipos de gasto", "Para ordenar en qué se va el dinero", access.can("expenses.manage_categories"), null, CategoriesRoute),
            MoreItem(R.drawable.f_llave, "Usuarios", "Quién puede entrar a la app", access.can("authorization.users.manage"), null, UsersRoute),
            MoreItem(R.drawable.f_celular, "Teléfonos", "Dónde está instalada la app", access.can("sync.devices.manage"), null, DevicesRoute),
        ),
    )
    val sections = groups + ("Este teléfono" to listOf(MoreItem(R.drawable.f_ajustes, "Ajustes", "Tu cuenta y la conexión", true, null, SettingsRoute)))
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = Gutter).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Más", Modifier.padding(top = 14.dp), style = Type.Title)
        sections.forEach { (title, items) ->
            val visible = items.filter { it.allowed }
            if (visible.isEmpty()) return@forEach
            SectionTitle(title)
            // El que queda solo en su fila la ocupa toda: no quedan huecos.
            visible.chunked(2).forEach { pair ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { item -> MoreTile(item, wide = pair.size == 1, Modifier.weight(1f)) { nav.open(item.route) } }
                }
            }
        }
    }
}

@Composable
private fun MoreTile(item: MoreItem, wide: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Panel(modifier.fillMaxHeight(), PaddingValues(14.dp), onClick = onClick) {
        if (wide) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconChip(item.icon)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = Type.Strong)
                    Text(item.detail, style = Type.Small, color = Tone.Gris)
                }
                if (item.value != null) Text(item.value, style = Type.Head, color = Tone.Ambar)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconChip(item.icon)
                Spacer(Modifier.weight(1f))
                if (item.value != null) Text(item.value, style = Type.Head, color = Tone.Ambar)
            }
            Text(item.title, Modifier.padding(top = 12.dp), style = Type.Strong)
            Text(item.detail, Modifier.padding(top = 2.dp), style = Type.Small, color = Tone.Gris)
        }
    }
}

/** Gastos anotados que todavía no salieron de la caja. */
@Composable
fun UnpaidScreen() {
    val core = LocalCore.current
    val nav = LocalNav.current
    val access = LocalAccess.current
    val notices = LocalNotices.current
    val pending by remember { core.till.pendingExpenses() }.live(emptyList())
    Page("Gastos sin pagar", { nav.back() }) {
        if (pending.isEmpty()) {
            Empty(R.drawable.f_listo, "No se debe nada", "Todos los gastos anotados ya están pagados.")
            return@Page
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            pending.forEach { expense ->
                Panel(padding = PaddingValues(16.dp)) {
                    Amount(expense.concept, expense.amount.quetzales(), strong = true)
                    Text(Days.parse(expense.expenseDate).since().capitalized(), style = Type.Small, color = Tone.Gris)
                    if (access.can("expenses.update")) {
                        Text("Ya se pagó en", Modifier.padding(top = 14.dp, bottom = 8.dp), style = Type.Strong)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Method.entries.forEach { method ->
                                QuietButton(method.label, {
                                    notices.attempt {
                                        val done = core.till.markPaid(expense, method)
                                        notices.done("${expense.concept}: pagado.", done.undo)
                                    }
                                }, Modifier.weight(1f), icon = if (method == Method.CASH) R.drawable.f_billete else R.drawable.f_banco)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen() {
    val core = LocalCore.current
    val container = LocalContainer.current
    val nav = LocalNav.current
    val notices = LocalNotices.current
    val context = LocalContext.current
    val status by core.sync.status.live(core.sync.status.value)
    val outbox by core.db.outbox().all().live(emptyList())
    val profile = container.sessions.profile
    var leaving by rememberSaveable { mutableStateOf(false) }
    Page("Ajustes", { nav.back() }) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Panel(padding = PaddingValues(16.dp)) {
                Text(profile?.shownName.orEmpty(), style = Type.Title)
                Text("Usuario ${profile?.username.orEmpty()}", style = Type.Body, color = Tone.Gris)
            }
            SectionTitle("Conexión con el sistema")
            Panel {
                val last = status.lastOk
                LinkRow(
                    if (status.trouble == null) R.drawable.f_nube else R.drawable.f_nube_off,
                    when {
                        status.running -> "Poniéndose al día…"
                        status.trouble == Trouble.OFFLINE -> "Sin internet"
                        status.trouble != null -> "El sistema no responde"
                        else -> "Todo al día"
                    },
                    { nav.open(PendingRoute) },
                    (if (last == null) "Todavía no se conecta" else "Última vez ${Days.of(last).friendly()}, ${Days.timeOf(last).friendly()}") +
                        if (outbox.isEmpty()) "" else ". ${plural(outbox.size, "cambio")} por subir",
                    if (status.trouble == null) Tone.VerdeSoft else Tone.AmbarSoft,
                )
            }
            QuietButton("Bajar todo otra vez", {
                notices.attempt {
                    notices.say("Bajando todo de nuevo…")
                    if (core.sync.downloadAgain()) notices.say("Listo, todo está al día.") else notices.fail("No se pudo conectar. Intentá cuando haya señal.")
                }
            }, Modifier.fillMaxWidth(), icon = R.drawable.ic_refresh, enabled = !status.running)
            Text("Usalo si algo se ve raro o distinto a otro teléfono. No borra nada.", style = Type.Small, color = Tone.Gris)
            SectionTitle("Versión de la app")
            val release by container.updates.available.live(container.updates.available.value)
            when (val new = release) {
                null -> QuietButton("Buscar actualización", {
                    notices.attempt { if (container.updates.check() == null) notices.say("Ya tenés la última versión.") }
                }, Modifier.fillMaxWidth(), icon = R.drawable.f_celular)
                else -> UpdateNote(new)
            }
            Text("Tenés la versión ${BuildConfig.VERSION_NAME}.", style = Type.Small, color = Tone.Gris)
            SectionTitle("Permisos del teléfono")
            QuietButton("Abrir los ajustes de la app", {
                context.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null)))
            }, Modifier.fillMaxWidth())
            QuietButton("Salir de mi cuenta", { leaving = true }, Modifier.fillMaxWidth(), Tone.Rojo, R.drawable.ic_logout)
        }
    }
    if (leaving) {
        Ask(
            "¿Salir de tu cuenta?",
            if (outbox.isEmpty() && container.sessions.remembersMe) "Este teléfono te recuerda: para volver, solo tocás Entrar."
            else if (outbox.isEmpty()) "Para volver a entrar vas a necesitar tu contraseña."
            else "Hay ${plural(outbox.size, "cambio")} sin subir. No se pierden, pero no se suben hasta que alguien vuelva a entrar.",
            "Salir", { notices.attempt { container.sessions.signOut() } }, { leaving = false }, color = Tone.Magenta, icon = R.drawable.f_candado,
        )
    }
}

/** Lo que falta por subir y lo que el sistema no aceptó. */
@Composable
fun PendingScreen() {
    val core = LocalCore.current
    val nav = LocalNav.current
    val notices = LocalNotices.current
    val status by core.sync.status.live(core.sync.status.value)
    val outbox by core.db.outbox().all().live(emptyList())
    val stuck = outbox.filter { it.state == "stuck" }
    val waiting = outbox.filter { it.state != "stuck" }
    var discarding by remember { mutableStateOf<Outbox?>(null) }
    Page("Lo que falta por subir", { nav.back() }) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (status.trouble) {
                Trouble.OFFLINE -> Note("Sin internet. Podés seguir trabajando: todo se guarda aquí y se sube solo cuando vuelva la señal.", icon = R.drawable.f_nube_off)
                Trouble.REVOKED -> Note("Este teléfono fue dado de baja. Hablá con el administrador.", color = Tone.Rojo, soft = Tone.RojoSoft)
                Trouble.SERVER -> Note("El sistema no responde. Se sigue intentando solo; no se pierde nada.", icon = R.drawable.f_alerta)
                null -> Unit
            }
            stuck.forEach { op ->
                Panel(padding = PaddingValues(16.dp)) {
                    Text(op.title, style = Type.Head)
                    Text(spanishReason(op.reason.orEmpty()), Modifier.padding(vertical = 8.dp), style = Type.Body)
                    if (op.entity == "order" && op.opType in listOf("create", "update")) {
                        BigButton("Corregir la boleta", { nav.open(ReceiveRoute(ticketId = op.entityId)) }, height = 54.dp)
                    } else if (op.entity == "customer") {
                        BigButton("Corregir los datos", { nav.open(CustomerEditRoute(op.entityId)) }, height = 54.dp)
                    } else if (op.rootId != op.entityId || op.entity == "order") {
                        QuietButton("Ver la boleta", { nav.open(TicketRoute(op.rootId)) }, Modifier.fillMaxWidth())
                    }
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        QuietButton("Intentar otra vez", {
                            notices.attempt {
                                core.sync.retry(op)
                                core.sync.runOnce()
                                when {
                                    core.db.outbox().list().none { it.seq == op.seq } -> notices.say("Listo, ya subió.")
                                    core.sync.status.value.trouble == null -> notices.fail("El sistema lo volvió a rechazar por lo mismo.")
                                }
                            }
                        }, Modifier.weight(1f), Tone.Tinta)
                        QuietButton("Olvidar este cambio", { discarding = op }, Modifier.weight(1f), Tone.Rojo)
                    }
                }
            }
            if (waiting.isNotEmpty()) {
                SectionTitle(if (status.trouble == null) "Subiendo" else "Esperando señal")
                Panel(padding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                    waiting.forEachIndexed { index, op ->
                        if (index > 0) Rule()
                        Amount(op.title, Days.timeOf(op.clientTs).friendly(), color = Tone.Gris)
                    }
                }
            }
            if (outbox.isEmpty()) Empty(R.drawable.f_nube, "Todo está al día", "Lo que se hizo en este teléfono ya está en el sistema.")
            if (status.trouble != null) QuietButton("Intentar ahora", { core.sync.poke() }, Modifier.fillMaxWidth(), Tone.Tinta, R.drawable.ic_refresh, enabled = !status.running)
        }
    }
    discarding?.let { op ->
        val isNew = op.opType == "create" && op.entity == "order"
        Ask(
            if (isNew) "¿Olvidar esta boleta?" else "¿Olvidar este cambio?",
            if (isNew) "La boleta se borra de este teléfono y nunca llega al sistema. Anotala de nuevo si la ropa sigue aquí."
            else "«${op.title}» no se va a guardar. Todo queda como está en el sistema.",
            "Olvidar", { notices.attempt { core.sync.discard(op); notices.say("Listo, quedó como dice el sistema.") } }, { discarding = null },
        )
    }
}
