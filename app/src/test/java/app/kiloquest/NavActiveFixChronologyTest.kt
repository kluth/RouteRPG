package app.kiloquest

import android.app.Application
import android.location.Location
import android.os.SystemClock
import app.kiloquest.nav.AnnouncementPlanner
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
class NavActiveFixChronologyTest {
    @Test fun delayedOnRouteFixDoesNotConsumeTheNextManeuverOrItsLane() = scenario { f ->
        val fresh = SystemClock.elapsedRealtimeNanos()
        f.fix(120.0, fresh)
        f.assertStep(0, f.a)
        val before = f.state()
        // At entry this old fix is both aged and out of order.
        f.fix(1130.0, fresh - 60_000_000_000L)
        f.assertUnchanged(before)
        // The intermediate fresh A fix also detects any hidden engine progress corruption.
        ShadowSystemClock.advanceBy(Duration.ofMillis(1))
        f.fix(140.0, SystemClock.elapsedRealtimeNanos())
        f.assertStep(0, f.a)
        ShadowSystemClock.advanceBy(Duration.ofMillis(1))
        f.fix(1130.0, SystemClock.elapsedRealtimeNanos())
        f.assertStep(1, f.b)
    }

    @Test fun rejectsAnAgedFixEvenBeforeFirstActiveObservation() = scenario { f ->
        val now = SystemClock.elapsedRealtimeNanos()
        val before = f.state()
        f.fix(1130.0, now - 60_000_000_000L)
        f.assertUnchanged(before)
        f.fix(120.0, now)
        f.assertStep(0, f.a)
    }

    @Test fun rejectsRecentNonIncreasingAndInvalidTimestampsWithoutPoisoningNextFix() = scenario { f ->
        val now = SystemClock.elapsedRealtimeNanos()
        f.fix(120.0, now)
        f.assertStep(0, f.a)
        val before = f.state()
        for (invalid in listOf(0L, -1L, now - 1L, now, now + 1L)) {
            f.fix(1130.0, invalid)
            f.assertUnchanged(before)
        }
        ShadowSystemClock.advanceBy(Duration.ofMillis(1))
        f.fix(1130.0, SystemClock.elapsedRealtimeNanos())
        f.assertStep(1, f.b)
    }

    private fun scenario(run: (Fixture) -> Unit) {
        ShadowSystemClock.advanceBy(Duration.ofSeconds(120))
        val f = Fixture()
        try {
            run(f)
        } finally {
            f.close()
        }
    }

    private class Fixture {
        private val nav = NavController(RuntimeEnvironment.getApplication())
        private val line = Polyline(listOf(LatLon(0.0, 0.0), LatLon(0.0, 0.02)))
        private val route = Route(line, listOf(
            Maneuver(15, "Turn A", null, null, emptyList(), 300.0, 1000.0),
            Maneuver(10, "Turn B", null, null, emptyList(), 1300.0, 900.0),
            Maneuver(4, "Arrive", null, null, emptyList(), line.lengthMeters, 0.0),
        ), line.lengthMeters, 200.0)
        val a = LaneGuidance(300.0, listOf(
            Lane(listOf("left"), true, true), Lane(listOf("right"), false, false),
        ))
        val b = LaneGuidance(1300.0, listOf(
            Lane(listOf("left"), false, false), Lane(listOf("right"), true, true),
        ))
        private val callback = nav.javaClass.getDeclaredMethod("onLocation", Location::class.java)
            .apply { isAccessible = true }

        init {
            AppNetwork.configure { true }
            field("engine").set(nav, GuidanceEngine(route))
            field("planner").set(nav, AnnouncementPlanner(route))
            field("laneAnnouncer").set(nav, LaneAnnouncer(route, listOf(a, b)))
            field("speedFetching").setBoolean(nav, true)
            @Suppress("UNCHECKED_CAST")
            val state = field("_state").get(nav) as MutableStateFlow<UiState>
            state.value = state.value.copy(route = route, navigating = true, sicknessMode = false,
                settings = state.value.settings.copy(laneHints = true, naviVoice = false,
                    composedNavVoice = false, overspeedWarning = false, photoPrompts = false,
                    breakSuggestions = false))
        }

        fun fix(meters: Double, observedNanos: Long) {
            callback.invoke(nav, Location("gps").apply {
                latitude = 0.0
                longitude = 0.02 * meters / route.lengthMeters
                elapsedRealtimeNanos = observedNanos
                time = 10_000L // wall clock deliberately constant
            })
        }

        fun state() = nav.state.value

        fun assertStep(index: Int, expected: LaneGuidance) {
            assertEquals(index, state().guidance?.nextManeuverIndex)
            assertEquals(expected, state().lanes)
        }

        fun assertUnchanged(before: UiState) {
            assertEquals(before.position, state().position)
            assertEquals(before.guidance, state().guidance)
            assertEquals(before.lanes, state().lanes)
        }

        fun close() {
            AppNetwork.configure { false }
            (field("scope").get(nav) as CoroutineScope).cancel()
        }
        private fun field(name: String) = nav.javaClass.getDeclaredField(name).apply { isAccessible = true }
    }
}
