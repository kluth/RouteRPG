package app.kiloquest

import android.app.Application
import android.content.Context
import android.os.Looper
import android.os.SystemClock
import app.kiloquest.nav.DiaryKind
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.OfflinePackCodec
import app.kiloquest.nav.PolylineCodec
import app.kiloquest.nav.SpeedProfile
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
class NavLivePreviewStartTest {
    private val source = LatLon(12.0, 31.0)
    private val nearby = LatLon(12.00004, 31.0)
    private val moved = LatLon(12.007, 31.0)
    private val target = LatLon(12.013, 31.01)
    private val place = Place("Synthetic target", target)
    private val requests = mutableListOf<String>()
    private val result = CompletableDeferred<String>()
    private lateinit var app: Application
    private lateinit var nav: NavController
    private lateinit var state: MutableStateFlow<UiState>
    private var allowedOnTestMain = true

    @Suppress("UNCHECKED_CAST")
    @Before fun arrange() {
        val testThread = Thread.currentThread()
        // Only controller Main-thread admission is opened. Net.kt performs its admission
        // inside Dispatchers.IO, on which the predicate always rejects before URL creation.
        AppNetwork.configure { Thread.currentThread() === testThread && allowedOnTestMain }
        val app = RuntimeEnvironment.getApplication()
        this.app = app
        ServerConfig.save(app.getSharedPreferences("qa_disposable_route", Context.MODE_PRIVATE),
            "https://routing.invalid", "")
        ShadowSystemClock.advanceBy(Duration.ofMinutes(3))
        nav = NavController(app) { request ->
            assertSame(testThread, Thread.currentThread())
            requests += request
            if (request.contains("\"format\":\"osrm\"")) """{"routes":[]}""" else result.await()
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
            OfflineStore(app).delete("qa-same-shape")
        }
    }

    @Test fun delayedPreviewCanStartWithANewerNearbyFix() {
        requestPreview()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(15))
        fix(nearby)
        publish()
        nav.startNavigation()
        assertStarted()
        assertNull(state.value.livePreviewOrigin)
        assertEquals(2, requests.size)
    }

    @Test fun displacedFreshFixCannotStartOldPreview() {
        requestPreview()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(15))
        fix(moved)
        publish()
        nav.startNavigation()
        assertBlocked()
        assertEquals(2, requests.size)
        assertSame(state.value.route, state.value.livePreviewOrigin?.route)
    }

    @Test fun staleFixCannotStartPreviewButANewNearFixCanRetry() {
        requestPreview()
        publish()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(11))
        nav.startNavigation()
        assertBlocked()
        fix(nearby)
        nav.startNavigation()
        assertStarted()
        assertNull(state.value.error)
        assertEquals(2, requests.size)
    }

    @Test fun delayedCoordinateIntentWithDisplacedFixDoesNotAutostartOrRetry() {
        requestPreview(viaIntent = true)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(15))
        fix(moved)
        publish()
        assertBlocked()
        assertEquals(2, requests.size)
    }

    @Test fun delayedCoordinateIntentWithNewerNearFixStillAutostarts() {
        requestPreview(viaIntent = true)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(15))
        fix(nearby)
        result.complete(body())
        idle()
        assertStarted()
        assertNull(state.value.livePreviewOrigin)
        assertEquals(2, requests.size)
    }

    @Test fun missingFixCannotStartPublishedPreview() {
        requestPreview()
        publish()
        state.value = state.value.copy(cameraFix = null)
        nav.startNavigation()
        assertBlocked()
        assertEquals(2, requests.size)
    }

    @Test fun cancelledPreviewCannotPublishFromALateResponse() {
        requestPreview()
        nav.stopNavigation()
        result.complete(body())
        idle()
        assertNull(state.value.route)
        assertNull(state.value.livePreviewOrigin)
        assertFalse(state.value.navigating)
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test fun savedRouteWithEqualGeometryDoesNotInheritTheOnlineGuard() {
        requestPreview()
        publish()
        val online = checkNotNull(state.value.route)
        OfflineStore(app).save(OfflinePackCodec.build(
            "qa-same-shape", "Synthetic pack", place.name, 1, online, SpeedProfile(),
            emptyList(), emptyList(), emptyList(), emptyList(), 1,
        ))
        allowedOnTestMain = false
        state.value = state.value.copy(cameraFix = null)
        nav.loadPack("qa-same-shape")
        val end = System.nanoTime() + 8_000_000_000L
        while (state.value.route === online && System.nanoTime() < end) {
            idle()
            Thread.sleep(5)
        }
        val saved = checkNotNull(state.value.route)
        assertNotSame(online, saved)
        assertEquals(online.line.points, saved.line.points)
        assertNull(state.value.livePreviewOrigin)
        nav.startNavigation()
        assertStarted()
        assertEquals(2, requests.size)
    }

    private fun requestPreview(viaIntent: Boolean = false) {
        if (viaIntent) nav.handleIntent(null, "google.navigation:q=${target.lat},${target.lon}")
        else nav.selectPlace(place)
        idle()
        assertTrue(state.value.busy)
        assertNull(state.value.route)
        assertEquals(1, requests.size)
        assertRequestOrigin(requests.single())
    }

    private fun publish() {
        result.complete(body())
        idle()
        assertFalse(state.value.busy)
        assertNotNull(state.value.route)
        assertEquals(source, state.value.livePreviewOrigin?.requestedFrom)
        assertSame(state.value.route, state.value.livePreviewOrigin?.route)
        assertEquals(2, requests.size)
        requests.forEach(::assertRequestOrigin)
    }

    private fun assertRequestOrigin(request: String) {
        val location = JSONObject(request).getJSONArray("locations").getJSONObject(0)
        assertEquals(source.lat, location.getDouble("lat"), 1e-9)
        assertEquals(source.lon, location.getDouble("lon"), 1e-9)
    }

    private fun assertBlocked() {
        assertFalse(state.value.navigating)
        assertFalse(state.value.diary.any { it.kind == DiaryKind.TRIP_START.name })
        assertNull(shadowOf(app).nextStartedService)
        assertEquals(R.string.error_no_position, state.value.error)
    }

    private fun assertStarted() {
        assertTrue(state.value.navigating)
        assertEquals(1, state.value.diary.count { it.kind == DiaryKind.TRIP_START.name })
        assertEquals(KeepAliveService::class.java.name, shadowOf(app).nextStartedService?.component?.className)
        assertNull(shadowOf(app).nextStartedService)
    }

    private fun fix(point: LatLon) {
        state.value = state.value.copy(position = point,
            cameraFix = CameraFix(point, null, null, SystemClock.elapsedRealtimeNanos(), 10f))
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun body(): String {
        val shape = PolylineCodec.encode(listOf(source, target))
        return """{"trip":{"summary":{"length":2.0,"time":180.0},"legs":[{"shape":${JSONObject.quote(shape)}}]}}"""
    }
}
