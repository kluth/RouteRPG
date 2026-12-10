package app.kiloquest

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.kiloquest.nav.AutobahnApi.CLOSURE
import app.kiloquest.nav.AutobahnApi.WARNING
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.Maneuver
import app.kiloquest.nav.Polyline
import app.kiloquest.nav.Route
import java.net.SocketTimeoutException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class TrafficPollCoverageTest {
    private lateinit var nav: NavController
    private lateinit var route: Route
    @Before fun setUp() {
        AppNetwork.configure { false } // Only in-memory fixture fetches; block actual network.
        nav = NavController(ApplicationProvider.getApplicationContext<Application>())
        route = fixtureRoute()
        mutable.value = nav.state.value.copy(route = route, navigating = true,
            settings = nav.state.value.settings.copy(detourSuggestions = false, naviVoice = false))
    }
    @After fun cleanUp() {
        (field("scope").get(nav) as CoroutineScope).cancel()
        AppNetwork.configure { false }
    }

    @Test fun failureAndInvalidEnvelopeKeepTheirSliceButHealthyOtherRoadAdvances() = runBlocking {
        seed()
        poll { road, service -> when (road to service) {
            "A1" to CLOSURE -> throw SocketTimeoutException("fixture")
            "A1" to WARNING -> """{"fault":[] }"""
            "A3" to CLOSURE -> incident(service, road, "A3-new")
            else -> empty(service)
        } }
        assertEquals(setOf("A1-close", "A1-warn", "A3-new"), ids())
    }

    @Test fun completeEmptyClearsOnlyThatRoadAndService() = runBlocking {
        seed()
        poll { road, service -> when (road to service) {
            "A1" to CLOSURE -> empty(service)
            "A1" to WARNING -> throw SocketTimeoutException("fixture")
            "A3" to CLOSURE -> """{"closure":[{"identifier":"broken"}]}"""
            else -> empty(service)
        } }
        assertEquals(setOf("A1-warn", "A3-close"), ids())
    }

    @Test fun mixedAndDuplicateSlicesCannotReplaceOrAddMarkers() = runBlocking {
        seed()
        poll { road, service -> when (road to service) {
            "A1" to CLOSURE -> """{"closure":[${row(road, "partial")},{"identifier":"broken"}]}"""
            "A1" to WARNING -> """{"warning":[${row(road, "dupe")},${row(road, "dupe")}]}"""
            "A3" to CLOSURE -> incident(service, road, "A3-new")
            else -> empty(service)
        } }
        assertEquals(setOf("A1-close", "A1-warn", "A3-new"), ids())
    }

    @Test fun delayedSuccessfulOlderPollCannotOverwriteNewerResult() = runBlocking {
        withTimeout(8000) {
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val old = async {
                poll { road, service -> when (road to service) {
                    "A1" to CLOSURE -> { entered.complete(Unit); release.await(); incident(service, road, "old") }
                    else -> empty(service)
                } }
            }
            entered.await()
            poll { road, service -> if (road == "A1" && service == CLOSURE) incident(service, road, "new") else empty(service) }
            assertEquals(setOf("new"), ids())
            release.complete(Unit)
            old.await()
            assertEquals(setOf("new"), ids())
        }
    }

    @Test fun olderSuccessCannotBecomeCurrentAfterLaterFailedPoll() = runBlocking {
        seed()
        withTimeout(8000) {
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val older = async {
                poll { road, service -> when (road to service) {
                    "A1" to CLOSURE -> { entered.complete(Unit); release.await(); incident(service, road, "older") }
                    else -> empty(service)
                } }
            }
            entered.await()
            poll { _, _ -> throw SocketTimeoutException("newer timeout") }
            release.complete(Unit)
            older.await()
            assertEquals(setOf("A1-close", "A1-warn", "A3-close"), ids())
        }
    }

    @Test fun stopAndNewSessionSameRouteIdentityCannotResurrectOldCoverage() = runBlocking {
        seed()
        withTimeout(8000) {
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val old = async { poll { road, service ->
                if (road == "A1" && service == CLOSURE) {
                    entered.complete(Unit); release.await(); incident(service, road, "after-stop")
                } else empty(service)
            } }
            entered.await()
            nav.stopNavigation()
            assertFalse(nav.state.value.navigating)
            assertEquals(emptySet<String>(), ids())
            mutable.value = nav.state.value.copy(route = route, navigating = true)
            release.complete(Unit)
            old.await()
            assertEquals(emptySet<String>(), ids())
            poll { _, _ -> throw SocketTimeoutException("new session") }
            assertEquals(emptySet<String>(), ids())
        }
    }

    @Test fun actualRouteReplacementInvalidatesOldSliceAndLateResponse() = runBlocking {
        seed()
        withTimeout(8000) {
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val old = async { poll { road, service ->
                if (road == "A1" && service == CLOSURE) {
                    entered.complete(Unit); release.await(); incident(service, road, "after-replace")
                } else empty(service)
            } }
            entered.await()
            val oldProjection = nav.state.value.incidents.first { it.incident.id == "A1-close" }
            val replacement = fixtureRoute(seconds = 999.0)
            mutable.value = nav.state.value.copy(proposal = RerouteProposal(replacement, emptyList(), 4, false, oldProjection))
            nav.acceptReroute()
            assertSame(replacement, nav.state.value.route)
            release.complete(Unit)
            old.await()
            poll { _, _ -> throw SocketTimeoutException("replacement") }
            assertEquals(emptySet<String>(), ids())
        }
    }

    @Test fun malformedLineAndNumericIdentifierAreNotAuthority() = runBlocking {
        seed()
        poll { road, service -> when (road to service) {
            "A1" to CLOSURE -> """{"closure":[{"identifier":"malformed-line","title":"A1 | QA","geometry":{"coordinates":[[0.02],[0.021,0.0]]},"coordinate":{"lat":0.0,"long":0.02}}]}"""
            "A1" to WARNING -> """{"warning":[{"identifier":123,"title":"A1 | QA","coordinate":{"lat":0.0,"long":0.02}}]}"""
            "A3" to CLOSURE -> incident(service, road, "A3-fresh")
            else -> empty(service)
        } }
        assertEquals(setOf("A1-close", "A1-warn", "A3-fresh"), ids())
    }

    @Test fun cancelledPollCannotCommitEarlyAuthoritativeSlice() = runBlocking {
        seed()
        withTimeout(8000) {
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val cancelled = async {
                poll { road, service -> when (road to service) {
                    "A1" to CLOSURE -> empty(service)
                    "A3" to WARNING -> { entered.complete(Unit); release.await(); empty(service) }
                    else -> throw SocketTimeoutException("fixture")
                } }
            }
            entered.await()
            cancelled.cancel()
            cancelled.join()
            assertEquals(setOf("A1-close", "A1-warn", "A3-close"), ids())
        }
    }

    @Test fun retainedClosureIsShownButCannotTriggerANewAnnouncementOrOffer() = runBlocking {
        val blocked = """{"closure":[{"identifier":"blocked","title":"A1 | QA","coordinate":{"lat":0.0,"long":0.02},"isBlocked":true}]}"""
        poll { road, service -> if (road == "A1" && service == CLOSURE) blocked else empty(service) }
        @Suppress("UNCHECKED_CAST")
        val announcements = field("announcedIncidents").get(nav) as MutableSet<String>
        assertEquals(setOf("blocked"), announcements)
        announcements.clear() // Observe a new announcement independently of previous duplicate suppression.
        poll { _, _ -> throw SocketTimeoutException("fixture") }
        assertEquals(setOf("blocked"), ids())
        assertEquals(emptySet<String>(), announcements)
        assertEquals(null, nav.state.value.proposal)
        poll { road, service -> if (road == "A1" && service == CLOSURE) blocked else empty(service) }
        assertEquals(setOf("blocked"), announcements)
    }

    private suspend fun seed() = poll { road, service -> when (road to service) {
        "A1" to CLOSURE -> incident(service, road, "A1-close")
        "A1" to WARNING -> incident(service, road, "A1-warn")
        "A3" to CLOSURE -> incident(service, road, "A3-close")
        else -> empty(service)
    } }.also { assertEquals(setOf("A1-close", "A1-warn", "A3-close"), ids()) }

    private suspend fun poll(provider: suspend (String, String) -> String) = nav.refreshTraffic(provider)
    private fun ids() = nav.state.value.incidents.map { it.incident.id }.toSet()
    private fun row(road: String, id: String) = """{"identifier":"$id","title":"$road | QA","coordinate":{"lat":0.0,"long":0.02},"isBlocked":false}"""
    private fun incident(service: String, road: String, id: String) = """{"$service":[${row(road, id)}]}"""
    private fun empty(service: String) = """{"$service":[]}"""
    private fun fixtureRoute(seconds: Double = 600.0): Route {
        val line = Polyline(listOf(LatLon(0.0, 0.0), LatLon(0.0, 0.1)))
        return Route(line, listOf(Maneuver(0, "", null, null, listOf("A1", "A3"), 0.0, line.lengthMeters)),
            line.lengthMeters, seconds)
    }
    private fun field(name: String) = NavController::class.java.getDeclaredField(name).apply { isAccessible = true }
    @Suppress("UNCHECKED_CAST")
    private val mutable get() = field("_state").get(nav) as MutableStateFlow<UiState>
}
