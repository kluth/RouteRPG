package app.kiloquest

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre

class KiloQuestApp : Application() {
    internal val audience by lazy { DeviceAudienceStore(getSharedPreferences("device_audience", MODE_PRIVATE)) }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val navDelegate = lazy { NavController(this) }
    val nav: NavController by navDelegate
    /** Hauptgeraet: gekoppelte Geraete (Bluetooth). */
    private val linkDelegate = lazy { app.kiloquest.link.LinkController(this, nav) }
    val link: app.kiloquest.link.LinkController by linkDelegate
    /** Dieses Geraet als Kinder-/Beifahrer-Geraet eines Hauptgeraets. */
    val linkClient: app.kiloquest.link.BtClient by lazy {
        app.kiloquest.link.BtClient(
            this, appScope, audience::onChildLink,
            isOfflineChild = {
                val access = audience.state.value
                access.audience == DeviceAudience.CHILD && !access.allowsNetwork
            },
            currentAgeBand = { nav.state.value.ageBand.name },
        )
    }

    override fun onCreate() {
        super.onCreate()
        AppNetwork.configure { audience.allowsNetwork }
        appScope.launch {
            var wasOnline = audience.allowsNetwork
            audience.state.collect { access ->
                if (MapLibre.hasInstance()) MapLibre.setConnected(if (access.allowsNetwork) null else false)
                if (wasOnline && !access.allowsNetwork) {
                    launch(Dispatchers.IO) { AppNetwork.requests.revoke() }
                    if (linkDelegate.isInitialized()) link.stopHosting()
                    if (navDelegate.isInitialized()) nav.stopOnlineActivity()
                }
                wasOnline = access.allowsNetwork
            }
        }
        ServerConfig.load(getSharedPreferences("kq", MODE_PRIVATE))
        VoiceCloudConfig.load(getSharedPreferences("kq", MODE_PRIVATE))
        ReminderScheduler.sync(this, SettingsStore.load(getSharedPreferences("kq", MODE_PRIVATE)).tripReminders)
    }
}
