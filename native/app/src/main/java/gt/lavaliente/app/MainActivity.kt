package gt.lavaliente.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import gt.lavaliente.app.core.Access
import gt.lavaliente.app.data.Session
import gt.lavaliente.app.ui.LocalAccess
import gt.lavaliente.app.ui.LocalContainer
import gt.lavaliente.app.ui.LocalCore
import gt.lavaliente.app.ui.LocalNav
import gt.lavaliente.app.ui.LocalToday
import gt.lavaliente.app.ui.Nav
import gt.lavaliente.app.ui.kit.Floor
import gt.lavaliente.app.ui.kit.LocalFloor
import gt.lavaliente.app.ui.kit.LocalNotices
import gt.lavaliente.app.ui.kit.NoticeBar
import gt.lavaliente.app.ui.live
import gt.lavaliente.app.ui.rememberToday
import gt.lavaliente.app.ui.screens.*
import gt.lavaliente.app.ui.theme.Tone
import gt.lavaliente.app.ui.theme.ValienteTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

class MainActivity : ComponentActivity() {
    /** El atajo con el que se abrió la app, hasta que se atiende. */
    private val shortcut = MutableStateFlow<String?>(null)

    /** Si la primera pantalla ya está armada: hasta entonces se deja la portada. */
    @Volatile private var placed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, Tone.Tinta.toArgb()),
        )
        val container = (application as App).container
        splash.setKeepOnScreenCondition { !placed }
        if (savedInstanceState == null) shortcut.value = intent?.action
        setContent { ValienteTheme { Root(container) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        shortcut.value = intent.action
    }

    @Composable
    private fun Root(container: Container) {
        val notices = container.notices
        val core = container.core.live(null).value ?: return
        val session by container.sessions.current.live(Session.Starting)
        val access = remember(session) { (session as? Session.Active)?.profile?.access ?: Access.NONE }
        CompositionLocalProvider(
            LocalContainer provides container,
            LocalCore provides core,
            LocalNotices provides notices,
            LocalAccess provides access,
            LocalToday provides rememberToday(),
            LocalFloor provides remember { Floor() },
            LocalFinished provides remember(core) { Finished() },
        ) {
            Box(Modifier.fillMaxSize().background(Tone.Fondo)) {
                when (val now = session) {
                    Session.Starting -> Unit
                    is Session.SignedOut -> { LoginScreen(now); Placed() }
                    is Session.Active -> {
                        val status by core.sync.status.live(core.sync.status.value)
                        // Inicio nace con sus datos puestos, no se va llenando a la vista.
                        val warm by remember(core) { combine(core.till.warm, core.tickets.open) { till, open -> till && open != null }.distinctUntilChanged() }
                            .live(core.till.warm.value && core.tickets.open.value != null)
                        if (!status.ready) { FirstSyncScreen(); Placed() } else if (warm) { SignedIn(); Placed() }
                    }
                }
                UpdatePermission()
                NoticeBar(notices, Modifier.align(Alignment.BottomCenter))
            }
        }
    }

    /** Avisa cuando lo que tiene al lado ya se midió y está por dibujarse. */
    @Composable
    private fun Placed() = LaunchedEffect(Unit) {
        withFrameNanos {}
        placed = true
    }

    @Composable
    private fun SignedIn() {
        val nav = rememberNavController()
        val wanted by shortcut.live(null)
        LaunchedEffect(wanted) {
            val route: Any? = when (wanted) {
                ACTION_RECEIVE -> ReceiveRoute()
                ACTION_DELIVER -> DeliverRoute
                ACTION_EXPENSE -> ExpenseRoute()
                else -> null
            }
            shortcut.value = null
            if (route != null) nav.navigate(route) { launchSingleTop = true }
        }
        val access = LocalAccess.current
        LaunchedEffect(access) { publishShortcuts(access) }
        NavHost(
            nav, MainRoute, Modifier.fillMaxSize(),
            enterTransition = { slideInHorizontally(tween(220)) { it / 5 } + fadeIn(tween(160)) },
            exitTransition = { fadeOut(tween(120)) },
            popEnterTransition = { fadeIn(tween(160)) },
            popExitTransition = { slideOutHorizontally(tween(200)) { it / 5 } + fadeOut(tween(140)) },
        ) {
            screen<MainRoute>(nav) { MainScreen() }
            screen<FindRoute>(nav) { FindScreen(it.toRoute<FindRoute>().text) }
            screen<ReceiveRoute>(nav) { entry -> entry.toRoute<ReceiveRoute>().let { ReceiveScreen(it.ticketId, it.customerId) } }
            screen<DeliverRoute>(nav) { DeliverScreen() }
            screen<HandRoute>(nav) { HandScreen(it.toRoute<HandRoute>().ticketId) }
            screen<AssignRoute>(nav) { entry -> entry.toRoute<AssignRoute>().let { AssignScreen(it.ticketId, it.finish) } }
            screen<TicketRoute>(nav) { entry -> entry.toRoute<TicketRoute>().let { TicketScreen(it.ticketId, it.pay) } }
            screen<ExpenseRoute>(nav) { ExpenseScreen(it.toRoute<ExpenseRoute>().expenseId) }
            screen<SellRoute>(nav) { SellScreen() }
            screen<CloseRoute>(nav) { CloseScreen(it.toRoute<CloseRoute>().day) }
            screen<ClosuresRoute>(nav) { ClosuresScreen() }
            screen<CustomersRoute>(nav) { CustomersScreen() }
            screen<CustomerRoute>(nav) { CustomerScreen(it.toRoute<CustomerRoute>().customerId) }
            screen<CustomerEditRoute>(nav) { entry -> entry.toRoute<CustomerEditRoute>().let { CustomerEditScreen(it.customerId, it.name) } }
            screen<DebtsRoute>(nav) { DebtsScreen() }
            screen<ForgottenRoute>(nav) { ForgottenScreen() }
            screen<ShelfRoute>(nav) { ShelfScreen() }
            screen<ProductRoute>(nav) { ProductScreen(it.toRoute<ProductRoute>().productId) }
            screen<StaffRoute>(nav) { StaffScreen() }
            screen<StaffAdminRoute>(nav) { StaffAdminScreen() }
            screen<ReportsRoute>(nav) { ReportsScreen() }
            screen<ServicesRoute>(nav) { ServicesScreen() }
            screen<ServiceRoute>(nav) { ServiceScreen(it.toRoute<ServiceRoute>().serviceId) }
            screen<GarmentsRoute>(nav) { GarmentsScreen() }
            screen<PromotionsRoute>(nav) { PromotionsScreen() }
            screen<UsersRoute>(nav) { UsersScreen() }
            screen<DevicesRoute>(nav) { DevicesScreen() }
            screen<CategoriesRoute>(nav) { CategoriesScreen() }
            screen<UnpaidRoute>(nav) { UnpaidScreen() }
            screen<SettingsRoute>(nav) { SettingsScreen() }
            screen<PendingRoute>(nav) { PendingScreen() }
        }
        FinishedSheet()
    }

    /** Mantener presionado el icono lleva directo a lo de todos los días. */
    private fun publishShortcuts(access: Access) {
        fun shortcut(id: String, label: Int, icon: Int, action: String) = ShortcutInfoCompat.Builder(this, id)
            .setShortLabel(getString(label))
            .setIcon(IconCompat.createWithResource(this, icon))
            .setIntent(Intent(this, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
            .build()
        val shortcuts = listOfNotNull(
            shortcut("recibir", R.string.atajo_recibir, R.drawable.atajo_recibir, ACTION_RECEIVE).takeIf { access.can("orders.create") },
            shortcut("entregar", R.string.atajo_entregar, R.drawable.atajo_entregar, ACTION_DELIVER).takeIf { access.can("orders.deliver") },
            shortcut("gasto", R.string.atajo_gasto, R.drawable.atajo_gasto, ACTION_EXPENSE).takeIf { access.can("expenses.create") },
        )
        runCatching { ShortcutManagerCompat.setDynamicShortcuts(this, shortcuts) }
    }

    companion object {
        const val ACTION_RECEIVE = "gt.lavaliente.RECIBIR"
        const val ACTION_DELIVER = "gt.lavaliente.ENTREGAR"
        const val ACTION_EXPENSE = "gt.lavaliente.GASTO"
    }
}

/** Una pantalla, con su propia vista de la navegación. */
private inline fun <reified T : Any> NavGraphBuilder.screen(nav: NavHostController, crossinline content: @Composable (NavBackStackEntry) -> Unit) =
    composable<T> { entry ->
        CompositionLocalProvider(LocalNav provides remember(entry) { Nav(nav, entry) }) { content(entry) }
    }
