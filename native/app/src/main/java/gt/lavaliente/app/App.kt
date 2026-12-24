package gt.lavaliente.app

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import gt.lavaliente.app.data.Catalog
import gt.lavaliente.app.data.Customers
import gt.lavaliente.app.data.Prefs
import gt.lavaliente.app.data.Sessions
import gt.lavaliente.app.data.Staff
import gt.lavaliente.app.data.Tickets
import gt.lavaliente.app.data.Till
import gt.lavaliente.app.data.Updates
import gt.lavaliente.app.data.Vault
import gt.lavaliente.app.data.db.AppDb
import gt.lavaliente.app.data.net.Api
import gt.lavaliente.app.data.net.VaultTokens
import gt.lavaliente.app.data.sync.DeviceInfo
import gt.lavaliente.app.data.sync.FeedWriter
import gt.lavaliente.app.data.sync.Store
import gt.lavaliente.app.data.sync.SyncEngine
import gt.lavaliente.app.data.sync.SyncWorker
import gt.lavaliente.app.ui.kit.Notices
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class App : Application() {
    lateinit var container: Container
        private set

    override fun onCreate() {
        super.onCreate()
        container = Container(this)
        container.start()
    }
}

/** Todo lo que usa la base local. Existe en cuanto la base abre. */
class Core(
    val db: AppDb,
    val sync: SyncEngine,
    val catalog: Catalog,
    val customers: Customers,
    val till: Till,
    val tickets: Tickets,
    val staff: Staff,
    val store: Store,
)

/** Las piezas de la app, armadas a mano y en un solo lugar. */
class Container(private val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val prefs = Prefs(app)
    val notices = Notices { checkNotNull(core.value).store }
    private val vault by lazy { Vault(app) }
    val api by lazy { Api(BuildConfig.API_BASE_URL, VaultTokens(vault)) }
    val sessions by lazy { Sessions(vault, api) }
    val updates by lazy { Updates(app, api, prefs, scope) }

    private val coreState = MutableStateFlow<Core?>(null)
    val core: StateFlow<Core?> = coreState
    val sync: SyncEngine get() = checkNotNull(coreState.value).sync

    suspend fun awaitReady(): Core = core.filterNotNull().first()

    fun start() {
        scope.launch(Dispatchers.IO) {
            sessions.restore()
            if (updates.settle()) notices.say("La app quedó actualizada.")
            val db = AppDb.open(app, vault)
            var engine: SyncEngine? = null
            val store = Store(db, FeedWriter()) { engine?.poke() }
            val device = DeviceInfo(prefs.deviceId, "${Build.MANUFACTURER} ${Build.MODEL}".trim().take(80), BuildConfig.VERSION_NAME)
            val sync = SyncEngine(db, api, sessions, store, device).also { engine = it }
            val till = Till(db, store, sessions, scope)
            sync.recall()
            launch { till.warmUp() }
            coreState.value = Core(
                db = db,
                sync = sync,
                catalog = Catalog(db, prefs, scope),
                customers = Customers(db, store, scope),
                till = till,
                tickets = Tickets(db, store, sessions, till, scope),
                staff = Staff(db, store, till, scope),
                store = store,
            )
            sync.start(scope)
            launch(Dispatchers.Main) { watchForeground(sync) }
            watchNetwork(sync)
            SyncWorker.keepFresh(app)
        }
        SingletonImageLoader.setSafe { context ->
            val http = api.http.newBuilder().addInterceptor { chain ->
                val token = runBlocking { api.bearer() }
                val request = chain.request().newBuilder().apply { if (token != null) header("Authorization", "Bearer $token") }
                chain.proceed(request.build())
            }.build()
            ImageLoader.Builder(context).components { add(OkHttpNetworkFetcherFactory(callFactory = { http })) }.crossfade(true).build()
        }
    }

    private fun watchForeground(sync: SyncEngine) {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                sync.foreground.value = true
                sync.poke()
                scope.launch { updates.checkQuietly() }
                scope.launch { runCatching { if (sessions.profile != null && api.signedIn) sessions.refreshProfile() } }
            }

            override fun onStop(owner: LifecycleOwner) {
                sync.foreground.value = false
                scope.launch { if (checkNotNull(core.value).db.outbox().count() > 0) SyncWorker.finishLater(app) }
            }
        })
    }

    private fun watchNetwork(sync: SyncEngine) {
        val manager = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = sync.poke()
        })
    }
}
