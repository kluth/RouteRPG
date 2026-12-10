package app.kiloquest

import android.app.Application
import androidx.work.Configuration
import androidx.work.WorkManager
import app.kiloquest.nav.GuidanceState
import app.kiloquest.nav.IncidentType
import app.kiloquest.nav.LaneGuidance
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.Polyline
import app.kiloquest.nav.Route
import app.kiloquest.nav.RouteIncident
import app.kiloquest.nav.TrafficIncident
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
@OptIn(ExperimentalCoroutinesApi::class)
class RerouteOfferOwnershipTest {
    private val scheduler = TestCoroutineScheduler()
    private lateinit var nav: NavController
    private lateinit var scope: CoroutineScope
    private lateinit var state: MutableStateFlow<UiState>
    private var allow = true
    private val a = routeAt(0.0)
    private val b = routeAt(0.2)
    private val altA = routeAt(0.05)
    private val altB = routeAt(0.10)
    private val start = a.line.points.first()
    private val target = Place("synthetic goal", a.line.points.last())

    @Before fun arrange() {
        Dispatchers.setMain(StandardTestDispatcher(scheduler))
        val testThread = Thread.currentThread()
        AppNetwork.configure { Thread.currentThread() === testThread && allow }
        val app = RuntimeEnvironment.getApplication()
        try {
            WorkManager.getInstance(app)
        } catch (_: IllegalStateException) {
            WorkManager.initialize(app, Configuration.Builder().build())
        }
        nav = NavController(app)
        @Suppress("UNCHECKED_CAST")
        state = field("_state") as MutableStateFlow<UiState>
        scope = field("scope") as CoroutineScope
        state.value = state.value.let { it.copy(
            route = a, navigating = true, position = start, destination = target,
            guidance = progress(350.0),
            settings = it.settings.copy(detourSuggestions = true, naviVoice = false,
                weatherHints = false, tripReminders = false),
        ) }
    }

    @After fun cleanup() {
        try {
            AppNetwork.configure { false }
            if (::scope.isInitialized) scope.cancel()
            scheduler.runCurrent()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test fun delayedOfferFromReplacedRouteCannotMutateCurrentState() {
        val waiting = pending("old")
        state.value = state.value.copy(route = b)
        val before = state.value
        waiting.complete(altA to emptyList())
        scheduler.runCurrent()
        assertSame(before, state.value)
        assertSame(b, state.value.route)
        assertNull(state.value.proposal)
    }

    @Test fun changedDestinationWithoutChangingRouteInvalidatesPendingOffer() {
        val waiting = pending("old-destination")
        state.value = state.value.copy(destination = Place("new goal", b.line.points.last()))
        val before = state.value
        waiting.complete(altA to emptyList())
        scheduler.runCurrent()
        assertSame(before, state.value)
        assertNull(state.value.proposal)
    }

    @Test fun disablingAndReenablingViaSettingsCannotRevivePendingOffer() {
        val waiting = pending("before-setting-change")
        nav.updateSettings { it.copy(detourSuggestions = false) }
        nav.updateSettings { it.copy(detourSuggestions = true) }
        waiting.complete(altA to emptyList())
        scheduler.runCurrent()
        assertNull(state.value.proposal)
    }

    @Test fun olderCompletionCannotOverwriteNewerOfferButFreshOwnerPublishes() {
        val old = pending("old")
        val fresh = pending("fresh")
        fresh.complete(altB to emptyList())
        scheduler.runCurrent()
        val approved = checkNotNull(state.value.proposal)
        assertSame(altB, approved.route)
        assertEquals("fresh", approved.incident.incident.id)
        assertSame(a, state.value.route)
        old.complete(altA to emptyList())
        scheduler.runCurrent()
        assertSame(approved, state.value.proposal)
    }

    @Test fun cancelledComputationThatReturnsItsFallbackCannotPublish() {
        val waiting = CompletableDeferred<Unit>()
        var entered = false
        var attemptedFallback = false
        val ri = rememberIncident("cancelled")
        val job: Job = scope.launch {
            nav.considerReroute(ri) { _, _, _ ->
                entered = true
                attemptedFallback = runCatching { waiting.await() }.isFailure
                altA to emptyList()
            }
        }
        scheduler.runCurrent()
        assertTrue(entered)
        job.cancel()
        scheduler.runCurrent()
        assertTrue(attemptedFallback)
        assertNull(state.value.proposal)
    }

    @Test fun accessRevokedBeforeOfferCompletionCannotPublish() {
        val waiting = pending("before-revocation")
        allow = false
        waiting.complete(altA to emptyList())
        scheduler.runCurrent()
        assertNull(state.value.proposal)
    }

    @Test fun sameRouteIncidentWithdrawalWhileComputingCannotPublish() {
        val waiting = pending("withdrawn")
        state.value = state.value.copy(incidents = emptyList())
        val before = state.value
        waiting.complete(altA to emptyList())
        scheduler.runCurrent()
        assertSame(before, state.value)
        assertSame(a, state.value.route)
        assertNull(state.value.proposal)
    }

    @Test fun newerIncidentDetailsWithSameIdCannotPublishPreviousOffer() {
        val waiting = pending("revised")
        val active = state.value.incidents.single()
        state.value = state.value.copy(incidents = listOf(active.copy(
            incident = active.incident.copy(blocked = false),
        )))
        waiting.complete(altA to emptyList())
        scheduler.runCurrent()
        assertNull(state.value.proposal)
    }

    @Test fun sameRouteProgressPastSectionCannotPublishEvenIfProjectionJumpsBack() {
        val waiting = pending("already-passed")
        state.value = state.value.copy(guidance = progress(650.0, projected = 480.0))
        val before = state.value
        waiting.complete(altA to emptyList())
        scheduler.runCurrent()
        assertSame(before, state.value)
        assertNull(state.value.proposal)
    }

    @Test fun noCurrentFixOrOffRouteOrNonfiniteProgressCannotPublish() {
        val noFix = pending("fix-gone")
        state.value = state.value.copy(guidance = null)
        noFix.complete(altA to emptyList())
        scheduler.runCurrent()
        assertNull(state.value.proposal)

        state.value = state.value.copy(guidance = progress(350.0))
        val offRoute = pending("off-route")
        state.value = state.value.copy(guidance = progress(350.0, offRoute = true))
        offRoute.complete(altA to emptyList())
        scheduler.runCurrent()
        assertNull(state.value.proposal)

        state.value = state.value.copy(guidance = progress(350.0))
        val invalid = pending("nonfinite")
        state.value = state.value.copy(guidance = progress(350.0, projected = Double.NaN))
        invalid.complete(altA to emptyList())
        scheduler.runCurrent()
        assertNull(state.value.proposal)
    }

    @Test fun sameIncidentStillCurrentAndApproachingCanPublishDespiteUpdatedDistance() {
        val waiting = pending("unchanged")
        val active = state.value.incidents.single()
        state.value = state.value.copy(
            guidance = progress(450.0),
            incidents = listOf(active.copy(aheadMeters = 50.0)),
        )
        waiting.complete(altA to emptyList())
        scheduler.runCurrent()
        assertSame(altA, checkNotNull(state.value.proposal).route)
    }

    private fun rememberIncident(id: String): RouteIncident = closure(id).also { ri ->
        state.value = state.value.copy(incidents = state.value.incidents + ri)
    }

    private fun progress(along: Double, projected: Double = along, offRoute: Boolean = false) =
        GuidanceState(along, if (offRoute) 100.0 else 0.0, offRoute, 0, 0.0,
            a.line.lengthMeters - along, false, projected)

    private fun pending(id: String): CompletableDeferred<Pair<Route, List<LaneGuidance>>> {
        val response = CompletableDeferred<Pair<Route, List<LaneGuidance>>>()
        var entered = false
        val ri = rememberIncident(id)
        scope.launch {
            nav.considerReroute(ri) { from, to, excludes ->
                assertEquals(start, from)
                assertEquals(target.position, to)
                assertTrue(excludes.isNotEmpty())
                entered = true
                response.await()
            }
        }
        scheduler.runCurrent()
        assertTrue("compute entered and deliberately suspended", entered)
        return response
    }

    private fun closure(id: String): RouteIncident {
        val inc = TrafficIncident(id, IncidentType.CLOSURE, "synthetic", id, "", null, true,
            listOf(a.line.points.first(), a.line.points.last()), false)
        return RouteIncident(inc, 500.0, 100.0, 150.0)
    }

    private fun routeAt(lat: Double): Route {
        val line = Polyline(listOf(LatLon(lat, 0.0), LatLon(lat, 0.054)))
        return Route(line, emptyList(), line.lengthMeters, 600.0)
    }

    private fun field(name: String): Any = checkNotNull(NavController::class.java.getDeclaredField(name)
        .apply { isAccessible = true }.get(nav))
}
