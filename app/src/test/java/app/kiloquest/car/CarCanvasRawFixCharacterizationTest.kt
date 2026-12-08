package app.kiloquest.car

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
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

/** Characterization of current Canvas behavior, not an acceptance test for the eventual fix. */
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
    fun firstRenderWithoutFixDrawsNearRouteOriginWithoutCurrentPositionCursor() {
        val frame = frame()
        try {
            assertRouteBendVisible(frame)
            // West of the center: the route runs east, so this detects only the white cursor ring.
            assertEquals(mapBackground, frame.getPixel(182, 200))
        } finally {
            frame.recycle()
        }
    }

    @Test
    fun rejectedLateralRawFixStillShiftsGeometryAndKeepsCurrentPositionCursor() {
        val now = 1_000_000_000L
        val accepted = CameraFix(a, null, null, now - 1, 5f)
        val rejected = CameraFix(b, null, null, now, 80f)
        assertTrue(accepted.isUsable(now))
        assertFalse(rejected.newerThan(accepted, now))

        state.value = state.value.copy(position = a, cameraFix = accepted)
        val before = frame()
        try {
            assertRouteBendVisible(before)
            assertEquals(Color.WHITE, before.getPixel(182, 200))
        } finally {
            before.recycle()
        }

        // Mirrors the controller publishing raw position independently of its qualified camera fix.
        state.value = state.value.copy(position = b)
        assertSame(accepted, state.value.cameraFix)
        val after = frame()
        try {
            // Fixed geometry probes are independent of the marker, which remains at the center.
            assertEquals(mapBackground, after.getPixel(248, 200))
            assertEquals(mapBackground, after.getPixel(274, 160))
            assertEquals(Color.WHITE, after.getPixel(182, 200))
            assertEquals(routeBlue, after.getPixel(200, 200))
        } finally {
            after.recycle()
        }
    }

    private fun assertRouteBendVisible(frame: Bitmap) {
        assertEquals(routeBlue, frame.getPixel(248, 200)) // Eastbound segment, outside cursor.
        assertEquals(routeBlue, frame.getPixel(274, 160)) // Northbound segment.
    }

    private fun frame(): Bitmap = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).also {
        // This is the actual production draw(Canvas) called by redraw() after locking the host
        // surface. A native bitmap canvas deliberately bypasses host callback/surface scheduling.
        CarMapRenderer::class.java.getDeclaredMethod("draw", Canvas::class.java)
            .apply { isAccessible = true }
            .invoke(renderer, Canvas(it))
    }

    private fun field(name: String) = NavController::class.java.getDeclaredField(name).apply {
        isAccessible = true
    }
}
