package app.kiloquest

import android.app.Application
import android.location.Location
import android.location.LocationManager
import androidx.test.core.app.ApplicationProvider
import app.kiloquest.game.AdventureSession
import app.kiloquest.game.QuestType
import app.kiloquest.nav.BreakPlanner
import app.kiloquest.nav.DiaryKind
import app.kiloquest.nav.GuidanceEngine
import app.kiloquest.nav.GuidanceState
import app.kiloquest.nav.IncidentType
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.Polyline
import app.kiloquest.nav.Route
import app.kiloquest.nav.RouteIncident
import app.kiloquest.nav.TrafficIncident
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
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

    private val controllers = mutableListOf<NavController>()

    @Before fun setup() {
        // Permit synthetic GPS on the test owner only, never provider requests on Dispatchers.IO.
        val owner = Thread.currentThread()
        AppNetwork.configure { Thread.currentThread() === owner }
    }

    @After fun resetNetworkPolicy() {
        AppNetwork.configure { false }
        controllers.forEach { (field("scope").get(it) as CoroutineScope).cancel() }
    }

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

    @Test fun acceptedDifferentRouteCannotArriveAtTheOldWaypointMeters() {
        val nav = seededNav()
        val replacement = otherRoute()
        offerReroute(nav, replacement)
        nav.acceptReroute()
        field("speedRetryAt").setLong(nav, Long.MAX_VALUE)
        assertSame(replacement, nav.state.value.route)
        assertNull(nav.state.value.proposal)

        gps(nav, 1000.0, 5f / 3.6f, latitude = 0.05, onRoute = replacement)
        assertEquals(1000.0, nav.state.value.guidance!!.projectedAlongMeters, 0.01)
        assertFalse(nav.state.value.guidance!!.isOffRoute)
        assertNull(nav.state.value.stopover)
        assertNull(field("stopoverAlong").get(nav))
        assertNoArrivalEffects(nav)
    }

    @Test fun sameRouteInstanceAndAnUnacceptedProposalKeepAnEligibleStop() {
        val nav = seededNav()
        offerReroute(nav, otherRoute())
        nav.dismissReroute()
        nav.acceptReroute() // No route was installed.
        assertSame(route, nav.state.value.route)
        assertEquals(StopoverPhase.HEADING, nav.state.value.stopover?.phase)
        offerReroute(nav, route)
        nav.acceptReroute()
        field("speedRetryAt").setLong(nav, Long.MAX_VALUE)

        gps(nav, 1000.0, 5f / 3.6f)
        assertEquals(StopoverPhase.ARRIVED, nav.state.value.stopover?.phase)
        assertEquals(QuestType.BREAK, nav.state.value.quest?.type)
        assertEquals(0L, planner(nav).drivingMs)
    }

    @Test fun viaCommitBindsNewMetersButAnUnusableViaDoesNotReplaceCurrentRoute() {
        val nav = seededNav()
        field("adventure").set(nav, AdventureSession(emptyList(), playerCount = 1))
        val replacement = otherRoute()
        // The successful Valhalla via-response path invokes this exact controller commit.
        viaCommit(nav, replacement, emptyList())
        assertSame(route, nav.state.value.route)
        assertEquals(StopoverPhase.HEADING, nav.state.value.stopover?.phase)
        assertEquals(1000.0, field("stopoverAlong").get(nav))
        assertEquals(R.string.error_route, nav.state.value.error)

        viaCommit(nav, replacement, listOf(1600.0))
        field("speedRetryAt").setLong(nav, Long.MAX_VALUE)
        assertSame(replacement, nav.state.value.route)
        assertEquals(1600.0, field("stopoverAlong").get(nav))
        gps(nav, 1000.0, 5f / 3.6f, latitude = 0.05, onRoute = replacement)
        assertEquals(StopoverPhase.HEADING, nav.state.value.stopover?.phase)
        assertNoArrivalEffects(nav)

        gps(nav, 1600.0, 5f / 3.6f, latitude = 0.05, onRoute = replacement)
        assertEquals(StopoverPhase.ARRIVED, nav.state.value.stopover?.phase)
        assertEquals(QuestType.BREAK, nav.state.value.quest?.type)
        assertEquals(0L, planner(nav).drivingMs)
    }

    @Test fun replacingRouteDoesNotDismissAnAlreadyReachedPause() {
        val nav = seededNav()
        gps(nav, 1000.0, 5f / 3.6f)
        val pause = nav.state.value.stopover
        assertEquals(StopoverPhase.ARRIVED, pause?.phase)
        val replacement = otherRoute()
        offerReroute(nav, replacement)
        nav.acceptReroute()
        assertSame(replacement, nav.state.value.route)
        assertEquals(pause, nav.state.value.stopover)

        nav.resumeAfterStopover()
        assertNull(nav.state.value.stopover)
        assertNull(field("stopoverAlong").get(nav))
    }

    private fun otherRoute(): Route {
        val alternativeLine = Polyline(listOf(LatLon(0.05, 0.0), LatLon(0.05, 0.054)))
        return Route(alternativeLine, emptyList(), alternativeLine.lengthMeters, 580.0)
    }

    private fun offerReroute(nav: NavController, replacement: Route) {
        val incident = TrafficIncident("fixture", IncidentType.CLOSURE, "synthetic", "Fixture", "", null, true,
            listOf(replacement.line.points.first()), false)
        val state = mutableState(nav)
        state.value = state.value.copy(
            proposal = RerouteProposal(replacement, emptyList(), 1, true, RouteIncident(incident, 500.0, 0.0, 500.0)),
        )
    }

    private fun viaCommit(nav: NavController, route: Route, waypoints: List<Double>) {
        val loadedType = Class.forName("app.kiloquest.LoadedRoute")
        val loaded = loadedType.getDeclaredConstructor(Route::class.java, List::class.java, List::class.java)
            .apply { isAccessible = true }.newInstance(route, emptyList<Any>(), waypoints)
        NavController::class.java.getDeclaredMethod("installStopoverRoute", loadedType, String::class.java)
            .apply { isAccessible = true }.invoke(nav, loaded, LABEL)
    }

    private fun seededNav(): NavController {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("kq", 0).edit().clear().commit()
        val nav = NavController(app).also { controllers += it }
        field("engine").set(nav, GuidanceEngine(route))
        field("lastReroute").setLong(nav, System.currentTimeMillis())
        field("speedRetryAt").setLong(nav, Long.MAX_VALUE)
        field("stopoverAlong").set(nav, 1000.0)
        val planner = planner(nav)
        planner.onTick(10_000L, 36.0)
        planner.onTick(25_000L, 36.0)
        val state = mutableState(nav)
        state.value = state.value.copy(
            route = route, navigating = true, stopover = StopoverState(LABEL, StopoverPhase.HEADING),
            settings = state.value.settings.copy(breakSuggestions = false, weatherHints = false),
        )
        return nav
    }

    @Suppress("UNCHECKED_CAST")
    private fun mutableState(nav: NavController) = field("_state").get(nav) as MutableStateFlow<UiState>

    private fun gps(nav: NavController, along: Double, mps: Float?, latitude: Double = 0.0, onRoute: Route = route) {
        val fix = Location(LocationManager.GPS_PROVIDER).apply {
            this.latitude = latitude
            longitude = onRoute.line.points.last().lon * along / onRoute.line.lengthMeters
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
