package app.kiloquest

import android.app.Application
import android.location.Location
import android.location.LocationManager
import androidx.test.core.app.ApplicationProvider
import app.kiloquest.game.QuestType
import app.kiloquest.nav.BreakPlanner
import app.kiloquest.nav.DiaryKind
import app.kiloquest.nav.GuidanceEngine
import app.kiloquest.nav.GuidanceState
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.Polyline
import app.kiloquest.nav.Route
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class StopoverArrivalTest {
    private val line = Polyline(listOf(LatLon(0.0, 0.0), LatLon(0.0, 0.054)))
    private val route = Route(line, emptyList(), line.lengthMeters, 600.0)

    @Before fun setup() { AppNetwork.configure { true } }
    @After fun resetNetworkPolicy() { AppNetwork.configure { false } }

    @Test fun passingStopClearsItWithoutArrivalAtLowOrUnknownSpeed() {
        for ((distance, speed) in listOf(401.0 to 2f, 401.0 to null, 4000.0 to 2f)) {
            val nav = seededNav()
            gps(nav, 1000.0 + distance, speed)
            assertNull(nav.state.value.stopover)
            assertNull(field("stopoverAlong").get(nav))
            assertNoArrivalEffects(nav)
        }
    }

    @Test fun boundedActualProjectionAndStrictSpeedThreshold() {
        for (along in listOf(939.0, 1061.0, 1400.0)) {
            val nav = seededNav()
            checkProjection(nav, along, 2.0)
            assertEquals(StopoverPhase.HEADING, nav.state.value.stopover?.phase)
            assertNoArrivalEffects(nav)
        }
        for (kmh in listOf(null, -0.1, Double.NaN, Double.POSITIVE_INFINITY, 15.0)) {
            val nav = seededNav()
            checkProjection(nav, 1000.0, kmh)
            assertEquals(StopoverPhase.HEADING, nav.state.value.stopover?.phase)
            assertNoArrivalEffects(nav)
        }
        for (along in listOf(940.0, 1060.0)) {
            val nav = seededNav()
            checkProjection(nav, along, 0.0)
            assertEquals(StopoverPhase.ARRIVED, nav.state.value.stopover?.phase)
        }
    }

    @Test fun unknownSpeedOrOffRouteFixDoesNotArriveEvenWithNearProgress() {
        val nav = seededNav()
        gps(nav, 1000.0, null)
        assertEquals(StopoverPhase.HEADING, nav.state.value.stopover?.phase)
        assertNoArrivalEffects(nav)
        gps(nav, 1000.0, 0f, latitude = 0.003)
        assertTrue(nav.state.value.guidance!!.isOffRoute)
        assertEquals(1000.0, nav.state.value.guidance!!.alongMeters, 0.01)
        assertEquals(StopoverPhase.HEADING, nav.state.value.stopover?.phase)
        assertNoArrivalEffects(nav)
    }

    @Test fun nearProgressDoesNotArriveAfterReturningBeforeTheStop() {
        val nav = seededNav()
        gps(nav, 1000.0, 8f) // Known but too fast to arrive.
        gps(nav, 700.0, 0f)
        val g = nav.state.value.guidance!!
        assertFalse(g.isOffRoute)
        assertEquals(1000.0, g.alongMeters, 0.01)
        assertEquals(700.0, g.projectedAlongMeters, 0.01)
        assertEquals(StopoverPhase.HEADING, nav.state.value.stopover?.phase)
        assertNoArrivalEffects(nav)
    }

    @Test fun closeOnRouteSlowFixKeepsExistingArrivalEffectsOnce() {
        val nav = seededNav()
        gps(nav, 1005.0, 2f)
        assertEquals(StopoverPhase.ARRIVED, nav.state.value.stopover?.phase)
        assertEquals(QuestType.BREAK, nav.state.value.quest?.type)
        assertEquals(1, nav.state.value.diary.count { it.kindOrNull == DiaryKind.QUEST && it.title == LABEL })
        assertEquals(0L, planner(nav).drivingMs)
        gps(nav, 1006.0, 2f)
        assertEquals(1, nav.state.value.diary.count { it.kindOrNull == DiaryKind.QUEST && it.title == LABEL })
    }

    private fun seededNav(): NavController {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("kq", 0).edit().clear().commit()
        val nav = NavController(app)
        field("engine").set(nav, GuidanceEngine(route))
        field("lastReroute").setLong(nav, System.currentTimeMillis())
        field("speedRetryAt").setLong(nav, Long.MAX_VALUE)
        field("stopoverAlong").set(nav, 1000.0)
        val planner = planner(nav)
        planner.onTick(10_000L, 36.0)
        planner.onTick(25_000L, 36.0)
        @Suppress("UNCHECKED_CAST")
        val state = field("_state").get(nav) as MutableStateFlow<UiState>
        state.value = state.value.copy(
            route = route, navigating = true, stopover = StopoverState(LABEL, StopoverPhase.HEADING),
            settings = state.value.settings.copy(breakSuggestions = false),
        )
        return nav
    }

    private fun gps(nav: NavController, along: Double, mps: Float?, latitude: Double = 0.0) {
        val fix = Location(LocationManager.GPS_PROVIDER).apply {
            this.latitude = latitude
            longitude = line.points.last().lon * along / line.lengthMeters
            accuracy = 8f
            elapsedRealtimeNanos = android.os.SystemClock.elapsedRealtimeNanos()
            if (mps != null) speed = mps
        }
        NavController::class.java.getDeclaredMethod("onLocation", Location::class.java)
            .apply { isAccessible = true }.invoke(nav, fix)
    }

    private fun checkProjection(nav: NavController, along: Double, kmh: Double?) {
        val g = GuidanceState(along, 0.0, false, 0, 0.0, 0.0, false)
        NavController::class.java.getDeclaredMethod("checkStopover", GuidanceState::class.java, Double::class.javaObjectType)
            .apply { isAccessible = true }.invoke(nav, g, kmh)
    }

    private fun assertNoArrivalEffects(nav: NavController) {
        assertNull(nav.state.value.quest)
        assertTrue(nav.state.value.diary.isEmpty())
        assertEquals(15_000L, planner(nav).drivingMs)
    }

    private fun planner(nav: NavController): BreakPlanner = field("breakPlanner").get(nav) as BreakPlanner
    private fun field(name: String) = NavController::class.java.getDeclaredField(name).apply { isAccessible = true }

    private companion object { const val LABEL = "Synthetic stop" }
}
