package app.kiloquest

import android.app.Application
import android.content.Context
import android.os.Looper
import android.os.SystemClock
import app.kiloquest.nav.LaneAnnouncer
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.PolylineCodec
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class NavInitialPrimaryResponseTest {
    private val source = LatLon(12.0, 31.0)
    private val target = LatLon(12.003, 31.012)
    private val primaryTurn = LatLon(12.002, 31.0)
    private val differentTurn = LatLon(12.0, 31.011)
    private val primary = listOf(source, primaryTurn, LatLon(12.012, 31.000), target)
    private val alternative = listOf(source, differentTurn, target)
    private val requests = mutableListOf<JSONObject>()
    private lateinit var app: Application
    private lateinit var nav: NavController
    private lateinit var state: MutableStateFlow<UiState>
    private var sameLaneShape = false

    @Suppress("UNCHECKED_CAST")
    @Before fun arrange() {
        val testThread = Thread.currentThread()
        // Route transport is injected. Real Net transport checks this on Dispatchers.IO.
        AppNetwork.configure { Thread.currentThread() === testThread }
        app = RuntimeEnvironment.getApplication()
        ServerConfig.save(app.getSharedPreferences("qa_primary_response", Context.MODE_PRIVATE), "https://routing.invalid", "")
        ShadowSystemClock.advanceBy(Duration.ofMinutes(3))
        nav = NavController(app) { request ->
            assertSame(testThread, Thread.currentThread())
            val obj = JSONObject(request)
            requests += obj
            if (obj.optString("format") == "osrm") laneResponse() else nativeResponse()
        }
        state = field("_state").get(nav) as MutableStateFlow<UiState>
        state.value = state.value.copy(
            position = source, cameraFix = CameraFix(source, null, null, SystemClock.elapsedRealtimeNanos(), 10f),
            settings = state.value.settings.copy(naviVoice = false, voiceCommands = false,
                weatherHints = false, photoPrompts = false),
        )
    }

    @After fun cleanup() {
        AppNetwork.configure { false }
        if (::nav.isInitialized) (field("scope").get(nav) as CoroutineScope).cancel()
        if (::app.isInitialized) ServerConfig.load(app.getSharedPreferences("qa_primary_response_reset", Context.MODE_PRIVATE))
    }

    @Test fun firstPreviewKeepsNativePrimaryAndIgnoresFarLanesFromAnotherPath() {
        selectAndAssertPrimary()
        assertNull((field("laneAnnouncer").get(nav) as LaneAnnouncer).current(0.0))
    }

    @Test fun matchingLanePayloadAddsLanesButDoesNotChangeTheSelectedPrimary() {
        sameLaneShape = true
        selectAndAssertPrimary()
        assertNotNull((field("laneAnnouncer").get(nav) as LaneAnnouncer).current(0.0))
    }

    private fun selectAndAssertPrimary() {
        nav.selectPlace(Place("Synthetic destination", target))
        shadowOf(Looper.getMainLooper()).idle()
        val actual = checkNotNull(state.value.route)
        assertFalse(state.value.busy)
        assertFalse(state.value.navigating)
        assertEquals(primary, actual.line.points)
        assertNotEquals(alternative, actual.line.points)
        assertEquals(3200.0, actual.lengthMeters, 0.0)
        assertEquals(510.0, actual.durationSeconds, 0.0)
        assertEquals(listOf("", "osrm"), requests.map { it.optString("format") })
        assertEquals(requests[0].getJSONArray("locations").toString(), requests[1].getJSONArray("locations").toString())
        assertFalse(requests[0].has("alternates"))
    }

    private fun nativeResponse() =
        """{"trip":${trip(primary, 3.2, 510)},"alternates":[{"trip":${trip(alternative, 1.5, 460)}}]}"""

    private fun trip(points: List<LatLon>, km: Double, time: Int): String =
        """{"summary":{"length":$km,"time":$time},"legs":[{"shape":${JSONObject.quote(PolylineCodec.encode(points))}}]}"""

    private fun laneResponse(): String {
        val turn = if (sameLaneShape) primaryTurn else differentTurn
        val geometry = JSONObject.quote(PolylineCodec.encode(if (sameLaneShape) primary else alternative))
        return """{"code":"Ok","routes":[{"geometry":$geometry,"legs":[{"steps":[{
            "maneuver":{"type":"turn","location":[${turn.lon},${turn.lat}]},
            "intersections":[{"lanes":[{"indications":["left"],"valid":true},{"indications":["right"],"valid":false}]}]
        }]}]}]}"""
    }

    private fun field(name: String) = NavController::class.java.getDeclaredField(name).apply { isAccessible = true }
}
