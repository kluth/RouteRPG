package app.kiloquest

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.Polyline
import app.kiloquest.nav.Route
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
class RerouteAcceptanceValidityTest {
    private lateinit var nav: NavController
    private lateinit var app: Application
    private lateinit var a: RerouteProposal
    private var allowed = true
    private val original = routeAt(0.0)
    private val alternate = routeAt(0.1)

    @Before fun arrange() {
        val owner = Thread.currentThread()
        AppNetwork.configure { Thread.currentThread() === owner && allowed }
        app = ApplicationProvider.getApplicationContext()
        try {
            WorkManager.getInstance(app)
        } catch (_: IllegalStateException) {
            WorkManager.initialize(app, Configuration.Builder().build())
        }
        nav = NavController(app)
        state().value = state().value.copy(
            route = original, navigating = true,
            settings = state().value.settings.copy(tripReminders = false),
        )
        a = publishSyntheticReroute(nav, state(), "A", alternate)
    }

    @After fun reset() {
        AppNetwork.configure { false }
        if (::nav.isInitialized) (field("scope").get(nav) as CoroutineScope).cancel()
        if (::app.isInitialized) ServerConfig.load(app.getSharedPreferences("kq_accept_scope_reset", Context.MODE_PRIVATE))
    }

    @Test fun sameVisibleAStillApplicableInstallsAndConsumesOffer() {
        nav.acceptReroute(a)
        assertSame(alternate, nav.state.value.route)
        assertNull(nav.state.value.proposal)
    }

    @Test fun sameVisibleADoesNotInstallAfterRouteOrDestinationChanges() {
        val valid = state().value
        expectRejected(valid.copy(route = routeAt(0.2)))
        expectRejected(valid.copy(destination = Place("different", alternate.line.points.last())))
    }

    @Test fun sameVisibleADoesNotInstallAfterIncidentWithdrawsOrChanges() {
        val valid = state().value
        expectRejected(valid.copy(incidents = emptyList()))
        expectRejected(valid.copy(incidents = listOf(a.incident.copy(
            incident = a.incident.incident.copy(blocked = false),
        ))))
        nav.dismissReroute(a)
        assertNull(nav.state.value.proposal)
    }

    @Test fun sameVisibleADoesNotInstallAfterPassOrInvalidGuidance() {
        val valid = state().value
        val fix = checkNotNull(valid.guidance)
        expectRejected(valid.copy(guidance = null))
        expectRejected(valid.copy(guidance = fix.copy(isOffRoute = true)))
        expectRejected(valid.copy(guidance = fix.copy(
            alongMeters = a.incident.alongMeters + a.incident.lengthMeters + 1,
            projectedAlongMeters = fix.alongMeters,
        )))
    }

    @Test fun sameVisibleAIsNotRevivedByTurningDetoursOffAndBackOn() {
        nav.updateSettings { it.copy(detourSuggestions = false) }
        expectRejected(state().value)
        nav.updateSettings { it.copy(detourSuggestions = true) }
        expectRejected(state().value)
    }

    @Test fun changedAvoidanceAndRevokedOnlineRoleRejectBothAcceptanceEntryPoints() {
        val valid = state().value
        expectRejected(valid.copy(settings = valid.settings.copy(
            avoidHighways = !valid.settings.avoidHighways,
        )))
        state().value = valid
        allowed = false
        expectRejected(state().value)
        nav.acceptReroute()
        assertSame(valid, state().value)
        assertSame(a, state().value.proposal)
    }

    @Test fun changedRoutingSnapshotRejectsSameVisibleAWithoutCallingAnyServer() {
        assertTrue(ServerConfig.save(app.getSharedPreferences("kq_accept_scope_new", Context.MODE_PRIVATE),
            "https://alternative.invalid/routing", ""))
        expectRejected(state().value)
    }

    @Test fun unboundSyntheticProposalHasNoAuthorityEvenWhenStillVisible() {
        val unbound = a.copy(source = null)
        state().value = state().value.copy(proposal = null)
        state().value = state().value.copy(proposal = unbound)
        assertSame(unbound, state().value.proposal)
        val before = state().value
        nav.acceptReroute(unbound)
        nav.acceptReroute()
        assertSame(before, state().value)
    }

    private fun expectRejected(invalid: UiState) {
        state().value = invalid
        val old = state().value
        assertSame(a, old.proposal)
        nav.acceptReroute(a)
        assertSame(old, state().value)
    }

    @Suppress("UNCHECKED_CAST")
    private fun state() = field("_state").get(nav) as MutableStateFlow<UiState>
    private fun field(name: String) = NavController::class.java.getDeclaredField(name).apply { isAccessible = true }
    private fun routeAt(lat: Double): Route {
        val line = Polyline(listOf(LatLon(lat, 0.0), LatLon(lat, 0.054)))
        return Route(line, emptyList(), line.lengthMeters, 600.0)
    }
}
