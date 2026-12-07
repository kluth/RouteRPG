package app.kiloquest

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.SystemClock
import app.kiloquest.nav.LatLon
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowSystemClock

/**
 * Characterizes the legacy pre-navigation path for #265 on a QA-only branch.
 * Assertions deliberately describe the existing defect, not the desired behavior.
 * The route server must be unset; no network route, Auto host or physical fix is involved.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class NavPreviewLegacyOriginTest {
    @Test fun noCachedFixStopsAtThePositionGate() = scenario(null) { nav ->
        assertNull(nav.state.value.position)
        nav.selectPlace(destination)
        assertEquals(R.string.error_no_position, nav.state.value.error)
        assertNull(nav.state.value.route)
        assertFalse(nav.state.value.navigating)
    }

    @Test fun oldCachedFixReachesTheServerGateDespiteMissingAccuracy() {
        ShadowSystemClock.advanceBy(Duration.ofMinutes(3))
        val now = SystemClock.elapsedRealtimeNanos()
        val cached = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 12.0
            longitude = 31.0
            elapsedRealtimeNanos = now - Duration.ofMinutes(2).toNanos()
            time = System.currentTimeMillis() - Duration.ofMinutes(2).toMillis()
        }
        assertTrue(cached.elapsedRealtimeNanos > 0L)
        assertEquals(Duration.ofMinutes(2).toNanos(), now - cached.elapsedRealtimeNanos)
        assertFalse(cached.hasAccuracy())
        scenario(cached) { nav ->
            assertEquals(LatLon(12.0, 31.0), nav.state.value.position)
            assertFalse(nav.state.value.navigating)
            nav.selectPlace(destination)
            assertEquals(R.string.error_no_server, nav.state.value.error)
            assertNull(nav.state.value.route)
            assertFalse(nav.state.value.navigating)
        }
    }

    private val destination = Place("Synthetic destination", LatLon(12.05, 31.1))

    private fun scenario(cached: Location?, run: (NavController) -> Unit) {
        AppNetwork.configure { false }
        val app = RuntimeEnvironment.getApplication()
        val nav = NavController(app)
        try {
            // Safety positive check: blank preferences alone may fall back to a build-time URL.
            ServerConfig.load(app.getSharedPreferences("qa_unconfigured_server", Context.MODE_PRIVATE))
            assertFalse("run only with the build-time route URL unset", ServerConfig.configured)
            shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
            assertTrue(nav.hasLocationPermission())
            val manager = checkNotNull(app.getSystemService(LocationManager::class.java))
            val gps = shadowOf(manager)
            gps.setLocationEnabled(true)
            gps.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
            if (cached != null) gps.setLastKnownLocation(LocationManager.GPS_PROVIDER, cached)
            assertNull(nav.state.value.position)
            // Only admit the synchronous bootstrapping call; no looper advance while online.
            AppNetwork.configure { true }
            try {
                nav.startLocationUpdates()
            } finally {
                AppNetwork.configure { false }
            }
            assertFalse("no transport authorization at selection time", AppNetwork.allowed)
            run(nav)
        } finally {
            AppNetwork.configure { false }
            // Test owns only this registration. The whole-app shutdown initializes the
            // native offline renderer, which is not an input to this Robolectric fixture.
            try {
                val field = NavController::class.java.getDeclaredField("listener").apply { isAccessible = true }
                app.getSystemService(LocationManager::class.java)?.removeUpdates(field.get(nav) as LocationListener)
            } finally {
                val field = NavController::class.java.getDeclaredField("scope").apply { isAccessible = true }
                (field.get(nav) as CoroutineScope).cancel()
            }
        }
    }
}
