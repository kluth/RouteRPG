package app.kiloquest

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre

internal const val isDiagnosticBuild = BuildConfig.PRIVATE_DIAGNOSTICS || BuildConfig.CORE_DIAGNOSTICS

class KiloQuestApp : Application() {
    internal val audience by lazy { DeviceAudienceStore(getSharedPreferences("device_audience", MODE_PRIVATE)) }
    internal fun canRecordDiagnostics(): Boolean =
        isDiagnosticBuild && audience.state.value.audience == DeviceAudience.ADULT
    internal val diagnostics by lazy {
        DiagnosticSession(::canRecordDiagnostics, travelAvailable = { BuildConfig.PRIVATE_DIAGNOSTICS },
            debugObserver = { if (BuildConfig.DEBUG && isDiagnosticBuild) android.util.Log.d("KiloDiag", it.name) })
    }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val navDelegate = lazy { NavController(this) }
    val nav: NavController by navDelegate
    /** Hauptgeraet: gekoppelte Geraete (Bluetooth). */
    private val linkDelegate = lazy { app.kiloquest.link.LinkController(this, nav) }
    val link: app.kiloquest.link.LinkController by linkDelegate
    /** Dieses Geraet als Kinder-/Beifahrer-Geraet eines Hauptgeraets. */
    val linkClient: app.kiloquest.link.BtClient by lazy {
        app.kiloquest.link.BtClient(this, appScope, audience::onChildLink)
    }

    override fun onCreate() {
        super.onCreate()
        AppNetwork.configure { audience.allowsNetwork }
        if (isDiagnosticBuild) DiagnosticHooks.install { diagnostics.record(it) }
        appScope.launch {
            var wasOnline = audience.allowsNetwork
            audience.state.collect { access ->
                if (isDiagnosticBuild && access.audience != DeviceAudience.ADULT) {
                    diagnostics.clear()
                    DiagnosticMail.clearAttachments(this@KiloQuestApp)
                }
                if (MapLibre.hasInstance()) MapLibre.setConnected(if (access.allowsNetwork) null else false)
                if (wasOnline && !access.allowsNetwork) {
                    launch(Dispatchers.IO) { AppNetwork.requests.revoke() }
                    if (linkDelegate.isInitialized()) link.stopHosting()
                    if (navDelegate.isInitialized()) nav.stopOnlineActivity()
                }
                wasOnline = access.allowsNetwork
            }
        }
        if (isDiagnosticBuild) DiagnosticMail.purgeExpired(this)
        ServerConfig.load(getSharedPreferences("kq", MODE_PRIVATE))
        VoiceCloudConfig.load(getSharedPreferences("kq", MODE_PRIVATE))
        ReminderScheduler.sync(this, SettingsStore.load(getSharedPreferences("kq", MODE_PRIVATE)).tripReminders)
    }
}
