package app.kiloquest.car

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import app.kiloquest.CameraFix
import app.kiloquest.NavController
import app.kiloquest.UiState
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.Polyline
import app.kiloquest.nav.Route
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** Native pixel regression for the active simple-map guard and parked preview control. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CarCanvasRawFixCharacterizationTest {
    private val a = LatLon(0.0, 0.0)
    private val b = LatLon(0.020, 0.0)
    private val points = Polyline(listOf(a, LatLon(0.0, 0.002), LatLon(0.002, 0.002)))
    private val route = Route(points, emptyList(), 445.0, 45.0)
    private val routeBlue = Color.rgb(30, 136, 229)
    private val mapBackground = Color.rgb(30, 34, 40)
    private lateinit var nav: NavController
    private lateinit var renderer: CarMapRenderer
    private lateinit var state: MutableStateFlow<UiState>

    @Before
    @Suppress("UNCHECKED_CAST")
    fun arrange() {
        nav = NavController(RuntimeEnvironment.getApplication()) { error("No route request is expected") }
        state = field("_state").get(nav) as MutableStateFlow<UiState>
        renderer = CarMapRenderer(nav)
        state.value = state.value.copy(
            navigating = true, route = route, position = null, cameraFix = null,
            speedLimit = null, lanes = null,
        )
    }

    @After
    fun cleanup() {
        if (::nav.isInitialized) (field("scope").get(nav) as CoroutineScope).cancel()
    }

    @Test
    fun firstActiveFrameHasNoRouteProjectionOrCursorWithoutAQualifiedFix() {
        assertFrame {
            assertEquals(mapBackground, getPixel(248, 200))
            assertEquals(mapBackground, getPixel(274, 160))
            assertEquals(mapBackground, getPixel(182, 200))
        }
        // Even a raw callback does not invent an active center.
        state.value = state.value.copy(position = b)
        assertFrame { assertEquals(mapBackground, getPixel(182, 200)) }
    }

    @Test
    fun rejectedRawFixCannotShiftProjectionAndExpiryHidesCursorUntilRecovery() {
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        val now = SystemClock.elapsedRealtimeNanos()
        val accepted = CameraFix(a, null, null, now - 1, 5f)
        val rejected = CameraFix(b, null, null, now, 80f)
        assertTrue(accepted.isUsable(now))
        assertFalse(rejected.newerThan(accepted, now))

        state.value = state.value.copy(position = a, cameraFix = accepted)
        assertFrame {
            assertRouteBendVisible(this)
            assertEquals(Color.WHITE, getPixel(182, 200))
        }

        // Mirrors the controller publishing raw position independently of its qualified camera fix.
        state.value = state.value.copy(position = b)
        assertSame(accepted, state.value.cameraFix)
        assertFrame {
            assertRouteBendVisible(this)
            assertEquals(Color.WHITE, getPixel(182, 200))
        }

        ShadowSystemClock.advanceBy(Duration.ofSeconds(11))
        assertFalse(accepted.isUsable(SystemClock.elapsedRealtimeNanos()))
        assertFrame {
            assertRouteBendVisible(this)
            assertEquals(mapBackground, getPixel(182, 200))
        }

        val c = LatLon(0.002, 0.002)
        state.value = state.value.copy(position = c, cameraFix =
            CameraFix(c, null, null, SystemClock.elapsedRealtimeNanos(), 5f))
        assertFrame {
            assertEquals(mapBackground, getPixel(248, 200))
            assertEquals(routeBlue, getPixel(200, 239)) // Northbound segment now approaches center.
            assertEquals(Color.WHITE, getPixel(182, 200))
        }
    }

    @Test
    fun parkedPreviewStillFitsRouteAndObservedExitClearsHeldCenter() {
        val accepted = CameraFix(a, null, null, SystemClock.elapsedRealtimeNanos(), 5f)
        state.value = state.value.copy(cameraFix = accepted, position = a)
        assertFrame { assertRouteBendVisible(this) }

        state.value = state.value.copy(navigating = false, cameraFix = null, position = null)
        assertFrame {
            assertEquals(routeBlue, getPixel(310, 200)) // Parked preview keeps its existing fit zoom.
            assertEquals(mapBackground, getPixel(182, 200))
        }
        state.value = state.value.copy(navigating = true)
        assertFrame {
            assertEquals(mapBackground, getPixel(248, 200))
            assertEquals(mapBackground, getPixel(182, 200))
        }
    }

    @Test
    fun lackOfMapProjectionDoesNotRemoveExistingSpeedLimitIndicator() {
        state.value = state.value.copy(speedLimit = 50)
        assertFrame {
            assertEquals(Color.WHITE, getPixel(48, 90))
            assertEquals(mapBackground, getPixel(248, 200))
        }
    }

    private fun assertFrame(check: Bitmap.() -> Unit) {
        val bitmap = frame()
        try {
            bitmap.check()
        } finally {
            bitmap.recycle()
        }
    }

    private fun assertRouteBendVisible(frame: Bitmap) {
        assertEquals(routeBlue, frame.getPixel(248, 200)) // Eastbound segment, outside cursor.
        assertEquals(routeBlue, frame.getPixel(274, 160)) // Northbound segment.
    }

    private fun frame(): Bitmap = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).also {
        // This is the actual production draw(Canvas) called by redraw() after locking the host
        // surface. A native bitmap canvas deliberately bypasses host callback/surface scheduling.
        renderer.redraw() // Observes guidance transitions even while the test has no host surface.
        CarMapRenderer::class.java.getDeclaredMethod("draw", Canvas::class.java, UiState::class.java)
            .apply { isAccessible = true }
            .invoke(renderer, Canvas(it), nav.state.value)
    }

    private fun field(name: String) = NavController::class.java.getDeclaredField(name).apply {
        isAccessible = true
    }
}
