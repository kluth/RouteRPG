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

/** Exercises the actual first-preview path without a configured server or live requests. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class NavInitialOriginTest {
    @Test fun staleAccurateFixDoesNotBecomeThePreviewOrigin() = scenario(120, 10f, false)
    @Test fun freshInaccurateFixDoesNotBecomeThePreviewOrigin() = scenario(1, 150f, false)
    @Test fun freshFixWithoutAccuracyDoesNotBecomeThePreviewOrigin() = scenario(1, null, false)
    @Test fun freshAccurateFixCanReachTheServerCheck() = scenario(1, 10f, true)

    private fun scenario(ageSeconds: Long, accuracyMeters: Float?, qualifies: Boolean) {
        AppNetwork.configure { false }
        ShadowSystemClock.advanceBy(Duration.ofMinutes(3))
        val app = RuntimeEnvironment.getApplication()
        val manager = checkNotNull(app.getSystemService(LocationManager::class.java))
        val nav = NavController(app)
        try {
            ServerConfig.load(app.getSharedPreferences("qa_unconfigured_server", Context.MODE_PRIVATE))
            assertFalse("run only with the build-time route URL unset", ServerConfig.configured)
            shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
            val managerShadow = shadowOf(manager)
            managerShadow.setLocationEnabled(true)
            managerShadow.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
            val point = LatLon(12.0, 31.0)
            val cached = Location(LocationManager.GPS_PROVIDER).apply {
                latitude = point.lat
                longitude = point.lon
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() - Duration.ofSeconds(ageSeconds).toNanos()
                time = System.currentTimeMillis() - Duration.ofSeconds(ageSeconds).toMillis()
                accuracyMeters?.let { accuracy = it }
            }
            managerShadow.setLastKnownLocation(LocationManager.GPS_PROVIDER, cached)
            AppNetwork.configure { true }
            try {
                nav.startLocationUpdates()
                assertEquals(point, nav.state.value.position)
                assertEquals(qualifies, nav.state.value.cameraFix?.position == point)
                nav.selectPlace(Place("Synthetic destination", LatLon(12.05, 31.1)))
                assertEquals(if (qualifies) R.string.error_no_server else R.string.error_no_position,
                    nav.state.value.error)
                assertNull(nav.state.value.route)
                assertFalse(nav.state.value.navigating)
            } finally {
                AppNetwork.configure { false }
            }
        } finally {
            try {
                val listener = NavController::class.java.getDeclaredField("listener").apply { isAccessible = true }
                manager.removeUpdates(listener.get(nav) as LocationListener)
            } finally {
                val scope = NavController::class.java.getDeclaredField("scope").apply { isAccessible = true }
                (scope.get(nav) as CoroutineScope).cancel()
            }
        }
    }
}
