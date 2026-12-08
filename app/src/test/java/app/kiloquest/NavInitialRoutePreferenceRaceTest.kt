package app.kiloquest

import android.app.Application
import android.content.Context
import android.os.Looper
import android.os.SystemClock
import androidx.work.Configuration
import androidx.work.WorkManager
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.PolylineCodec
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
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
class NavInitialRoutePreferenceRaceTest {
    private val source = LatLon(12.0, 31.0)
    private val target = LatLon(12.013, 31.01)
    private val place = Place("Synthetic target", target)
    private val requests = mutableListOf<String>()
    private val pending = mutableListOf<CompletableDeferred<String>>()
    private lateinit var app: Application
    private lateinit var nav: NavController
    private lateinit var state: MutableStateFlow<UiState>

    @Suppress("UNCHECKED_CAST")
    @Before fun arrange() {
        val testThread = Thread.currentThread()
        // Only controller Main-thread admission is opened. Net.kt performs its admission
        // inside Dispatchers.IO, on which the predicate always rejects before URL creation.
        AppNetwork.configure { Thread.currentThread() === testThread }
        val app = RuntimeEnvironment.getApplication()
        this.app = app
        try {
            WorkManager.getInstance(app)
        } catch (_: IllegalStateException) {
            WorkManager.initialize(app, Configuration.Builder().build())
        }
        ServerConfig.save(app.getSharedPreferences("qa_initial_route_preferences", Context.MODE_PRIVATE),
            "https://routing.invalid", "")
        ShadowSystemClock.advanceBy(Duration.ofMinutes(3))
        nav = NavController(app) { request ->
            assertSame(testThread, Thread.currentThread())
            requests += request
            if (request.contains("\"format\":\"osrm\"")) """{"routes":[]}""" else CompletableDeferred<String>().also { pending.add(it) }.await()
        }
        state = NavController::class.java.getDeclaredField("_state").apply { isAccessible = true }
            .get(nav) as MutableStateFlow<UiState>
        state.value = state.value.copy(
            settings = state.value.settings.copy(naviVoice = false, voiceCommands = false,
                weatherHints = false, photoPrompts = false),
        )
        fix(source)
    }

    @After fun cleanup() {
        AppNetwork.configure { false }
        if (::nav.isInitialized) {
            (NavController::class.java.getDeclaredField("scope").apply { isAccessible = true }
                .get(nav) as CoroutineScope).cancel()
        }
        if (::app.isInitialized) {
            ServerConfig.load(app.getSharedPreferences("qa_reset_route", Context.MODE_PRIVATE))
        }
    }

    @Test fun delayedFirstPreviewCanPublishWithNoLongerSelectedAvoidance() {
        initialTollAvoidance()
        select()
        assertCosting(requests.single(), tolls = true, highways = false)

        nav.updateSettings { it.copy(avoidTolls = false, avoidHighways = true) }
        assertFalse(state.value.settings.avoidTolls)
        assertTrue(state.value.settings.avoidHighways)
        pending.single().complete(body(180))
        idle()

        assertPublished(180)
        assertEquals(2, requests.size)
        assertEquals("osrm", JSONObject(requests[1]).getString("format"))
        // The lane request continues to match the old main route, not the current preferences.
        requests.forEach { assertCosting(it, tolls = true, highways = false) }
    }

    @Test fun unrelatedSettingChangeStillAllowsThePendingPreview() {
        initialTollAvoidance()
        select()
        nav.updateSettings { it.copy(photoPrompts = true) }
        pending.single().complete(body(181))
        idle()

        assertTrue(state.value.settings.photoPrompts)
        assertPublished(181)
        assertEquals(2, requests.size)
        requests.forEach { assertCosting(it, tolls = true, highways = false) }
    }

    @Test fun explicitNewSelectionUsesCurrentPreferencesAndWinsOverLateOldReply() {
        initialTollAvoidance()
        select()
        nav.updateSettings { it.copy(avoidTolls = false, avoidHighways = true) }
        select()
        assertEquals(2, pending.size)
        assertCosting(requests[0], tolls = true, highways = false)
        assertCosting(requests[1], tolls = false, highways = true)

        pending[1].complete(body(260))
        idle()
        val latest = assertPublished(260)
        assertCosting(requests[2], tolls = false, highways = true)
        pending[0].complete(body(180))
        idle()
        assertSame(latest, assertPublished(260))
        assertEquals(4, requests.size)
        assertCosting(requests[3], tolls = true, highways = false)
    }

    private fun initialTollAvoidance() = nav.updateSettings {
        it.copy(avoidTolls = true, avoidHighways = false, avoidFerries = false, tripReminders = false)
    }

    private fun select() {
        nav.selectPlace(place)
        idle()
        assertTrue(state.value.busy)
        assertNull(state.value.route)
        assertEquals(place, state.value.destination)
    }

    private fun assertPublished(seconds: Int): app.kiloquest.nav.Route {
        assertFalse(state.value.busy)
        assertFalse(state.value.navigating)
        assertNull(state.value.error)
        val route = checkNotNull(state.value.route)
        assertEquals(seconds.toDouble(), route.durationSeconds, 0.0)
        assertSame(route, state.value.livePreviewOrigin?.route)
        assertNull(shadowOf(app).nextStartedService)
        return route
    }

    private fun assertCosting(request: String, tolls: Boolean, highways: Boolean) {
        val auto = JSONObject(request).getJSONObject("costing_options").getJSONObject("auto")
        assertEquals(tolls, auto.has("use_tolls"))
        assertEquals(highways, auto.has("use_highways"))
        if (tolls) assertEquals(0.0, auto.getDouble("use_tolls"), 0.0)
        if (highways) assertEquals(0.0, auto.getDouble("use_highways"), 0.0)
        assertFalse(auto.has("use_ferry"))
    }

    private fun fix(point: LatLon) {
        state.value = state.value.copy(position = point,
            cameraFix = CameraFix(point, null, null, SystemClock.elapsedRealtimeNanos(), 10f))
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun body(seconds: Int): String {
        val shape = PolylineCodec.encode(listOf(source, target))
        return """{"trip":{"summary":{"length":2.0,"time":${seconds.toDouble()}},"legs":[{"shape":${JSONObject.quote(shape)}}]}}"""
    }
}
