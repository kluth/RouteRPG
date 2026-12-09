package app.kiloquest.car

import android.content.Intent
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.ScreenManager
import androidx.car.app.Session
import androidx.car.app.model.Action
import androidx.car.app.model.MessageTemplate
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import app.kiloquest.isDiagnosticBuild
import app.kiloquest.DiagnosticEvent
import app.kiloquest.KiloQuestApp
import app.kiloquest.R
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre

class KiloQuestSession : Session() {
    private val app get() = carContext.applicationContext as KiloQuestApp

    private val access = CarSessionAccess { app.audience.allowsNetwork }

    override fun onNewIntent(intent: Intent) {
        if (access.isOnline) intent.dataString?.let { app.nav.handleIntent(intent.action, it) }
    }

    override fun onCreateScreen(intent: Intent): Screen {
        access.begin()
        if (!access.isOnline) return OfflineCarScreen(carContext)
        if (isDiagnosticBuild) app.diagnostics.record(DiagnosticEvent.AUTO_CONNECTED)
        val nav = app.nav
        onNewIntent(intent)
        if (nav.hasLocationPermission()) nav.startLocationUpdates()
        MapLibre.getInstance(app)
        val map = CarMapView(carContext, nav) { access.isOnline }
        val screen = NavScreen(carContext, nav, map) { access.isOnline }
        val appManager = carContext.getCarService(AppManager::class.java)
        var surfaceAttached = false

        fun closeSurface() {
            map.close()
            if (surfaceAttached) {
                surfaceAttached = false
                appManager.setSurfaceCallback(null)
            }
        }

        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                if (access.isOnline) {
                    appManager.setSurfaceCallback(map.surfaceCallback)
                    surfaceAttached = true
                }
            }

            override fun onDestroy(owner: LifecycleOwner) {
                if (isDiagnosticBuild) app.diagnostics.record(DiagnosticEvent.AUTO_DISCONNECTED)
                access.revoke()
                closeSurface()
            }
        })
        lifecycleScope.launch {
            app.audience.state.collect {
                if (!it.allowsNetwork && access.revoke()) {
                    try {
                        closeSurface()
                    } finally {
                        // Only the top screen can invalidate; discard old search/quiz UI and callbacks.
                        carContext.getCarService(ScreenManager::class.java).popToRoot()
                        screen.invalidate()
                    }
                }
            }
        }
        lifecycleScope.launch { nav.state.collect { if (access.isOnline) map.update() } }
        return screen
    }
}

internal fun offlineCarTemplate(carContext: CarContext) =
    MessageTemplate.Builder(carContext.getString(R.string.device_online_car))
        .setTitle(carContext.getString(R.string.app_name))
        .setHeaderAction(Action.APP_ICON)
        .build()

private class OfflineCarScreen(carContext: CarContext) : Screen(carContext) {
    override fun onGetTemplate() = offlineCarTemplate(carContext)
}
