package app.kiloquest

import android.app.Application
import android.location.Location
import android.os.SystemClock
import androidx.work.Configuration
import androidx.work.WorkManager
import app.kiloquest.nav.GuidanceEngine
import app.kiloquest.nav.Lane
import app.kiloquest.nav.LaneAnnouncer
import app.kiloquest.nav.LaneGuidance
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.Maneuver
import app.kiloquest.nav.Polyline
import app.kiloquest.nav.Route
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class NavLaneSwitchPublicationTest {
    @Test fun offClearsSharedLaneAndOnWaitsForAnotherAcceptedFix() {
        val app = RuntimeEnvironment.getApplication()
        if (runCatching { WorkManager.getInstance(app) }.isFailure) {
            WorkManager.initialize(app, Configuration.Builder().build())
        }
        val nav = NavController(app)
        fun field(name: String) = nav.javaClass.getDeclaredField(name).apply { isAccessible = true }
        try {
            AppNetwork.configure { true }
            val line = Polyline(listOf(LatLon(0.0, 0.0), LatLon(0.0, 0.02)))
            val route = Route(line, listOf(
                Maneuver(15, "Turn left", null, null, emptyList(), 300.0, line.lengthMeters - 300.0),
                Maneuver(4, "Arrive", null, null, emptyList(), line.lengthMeters, 0.0),
            ), line.lengthMeters, 200.0)
            val lane = LaneGuidance(300.0, listOf(
                Lane(listOf("left"), true, true), Lane(listOf("right"), false, false),
            ))
            field("engine").set(nav, GuidanceEngine(route))
            field("laneAnnouncer").set(nav, LaneAnnouncer(route, listOf(lane)))
            // This test must never access the live route/speed provider.
            field("speedFetching").setBoolean(nav, true)
            @Suppress("UNCHECKED_CAST")
            val state = field("_state").get(nav) as MutableStateFlow<UiState>
            state.value = state.value.copy(route = route, navigating = true, sicknessMode = false,
                settings = state.value.settings.copy(laneHints = true, naviVoice = false,
                    overspeedWarning = false, photoPrompts = false, breakSuggestions = false,
                    tripReminders = false))
            val callback = nav.javaClass.getDeclaredMethod("onLocation", Location::class.java)
                .apply { isAccessible = true }
            fun fix(meters: Double, observedNanos: Long) {
                callback.invoke(nav, Location("gps").apply {
                    latitude = 0.0
                    longitude = 0.02 * meters / line.lengthMeters
                    elapsedRealtimeNanos = observedNanos
                    time = 10_000L
                })
            }
            ShadowSystemClock.advanceBy(Duration.ofSeconds(30))
            val first = SystemClock.elapsedRealtimeNanos()
            fix(120.0, first)
            assertEquals(lane, nav.state.value.lanes)
            val guidanceBefore = requireNotNull(nav.state.value.guidance)
            val positionBefore = nav.state.value.position

            nav.updateSettings { it.copy(laneHints = false) }
            assertFalse(nav.state.value.settings.laneHints)
            assertNull("Auto HUD observes this publication without reading the settings flag", nav.state.value.lanes)
            assertSame(route, nav.state.value.route)
            assertEquals(guidanceBefore, nav.state.value.guidance)
            assertEquals(positionBefore, nav.state.value.position)

            nav.updateSettings { it.copy(laneHints = true) }
            assertTrue(nav.state.value.settings.laneHints)
            assertNull("switch back on must not reconstruct the old lane", nav.state.value.lanes)
            fix(130.0, first)
            assertNull("same acquisition timestamp is not a new fix", nav.state.value.lanes)
            assertEquals(guidanceBefore, nav.state.value.guidance)
            ShadowSystemClock.advanceBy(Duration.ofMillis(1))
            fix(140.0, SystemClock.elapsedRealtimeNanos())
            assertEquals(lane, nav.state.value.lanes)
            assertEquals(guidanceBefore.nextManeuverIndex, nav.state.value.guidance?.nextManeuverIndex)
        } finally {
            AppNetwork.configure { false }
            (field("scope").get(nav) as CoroutineScope).cancel()
        }
    }
}
