package app.kiloquest

import android.Manifest
import android.app.Application
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import app.kiloquest.nav.LatLon
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PhoneZoomLocationInputTest {
    @After fun reset() = AppNetwork.configure { false }

    @Test fun sdkCachedThenFreshSameCoordinateDoesNotSpendZoomUntilFresh() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        AppNetwork.configure { true }
        val controller = NavController(app)
        val gps = shadowOf(app.getSystemService(LocationManager::class.java))
        gps.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        val camera = PhoneInitialFollowZoom()
        val point = LatLon(12.0, 31.0)
        val now = 90_000_000_000L
        fun sdkLocation(at: Long) = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = point.lat
            longitude = point.lon
            accuracy = 8f
            elapsedRealtimeNanos = at
        }
        fun anchor() = controller.state.value.let { camera.target(true, it.position, it.positionFixElapsedNanos, now) }

        gps.setLastKnownLocation(LocationManager.GPS_PROVIDER, sdkLocation(now - 40_000_000_000L))
        controller.startLocationUpdates()
        assertEquals(point, controller.state.value.position)
        assertEquals(now - 40_000_000_000L, controller.state.value.positionFixElapsedNanos)
        assertNull(anchor())

        gps.simulateLocation(sdkLocation(now - 1_000_000_000L))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(point, controller.state.value.position)
        assertEquals(now - 1_000_000_000L, controller.state.value.positionFixElapsedNanos)
        assertEquals(point, anchor())
        assertNull(anchor())
    }
}
