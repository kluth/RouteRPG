package app.kiloquest

import android.app.Application
import androidx.test.core.app.ApplicationProvider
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
class RerouteProposalActionTest {
    private lateinit var nav: NavController
    private val original = routeAt(0.0)
    private lateinit var a: RerouteProposal
    private lateinit var b: RerouteProposal

    @Before fun init() {
        val owner = Thread.currentThread()
        AppNetwork.configure { Thread.currentThread() === owner }
        nav = NavController(ApplicationProvider.getApplicationContext<Application>())
        state().value = state().value.copy(
            route = original, navigating = true,
            settings = state().value.settings.copy(weatherHints = false),
        )
        a = publishSyntheticReroute(nav, state(), "A", routeAt(0.05))
    }

    @After fun cleanup() {
        if (::nav.isInitialized) (field("scope").get(nav) as CoroutineScope).cancel()
        AppNetwork.configure { false }
    }

    @Test fun delayedAcceptForAStillCannotInstallB() {
        val acceptOld = { nav.acceptReroute(a) }
        b = publishSyntheticReroute(nav, state(), "B", routeAt(0.10))
        acceptOld()
        assertSame(original, nav.state.value.route)
        assertSame(b, nav.state.value.proposal)

        nav.acceptReroute(b)
        assertSame(b.route, nav.state.value.route)
        assertNull(nav.state.value.proposal)
    }

    @Test fun delayedDismissForADoesNotDismissB() {
        val dismissOld = { nav.dismissReroute(a) }
        b = publishSyntheticReroute(nav, state(), "B", routeAt(0.10))
        dismissOld()
        assertSame(original, nav.state.value.route)
        assertSame(b, nav.state.value.proposal)

        nav.dismissReroute(b)
        assertNull(nav.state.value.proposal)
        assertSame(original, nav.state.value.route)
    }

    @Test fun displayedProposalIsNotAnIdleCallbackTokenForAnEqualReplacement() {
        val equalReplacement = a.copy()
        assertEquals(a, equalReplacement)
        assertNotSame(a, equalReplacement)
        state().value = state().value.copy(proposal = null)
        state().value = state().value.copy(proposal = equalReplacement)
        assertSame(equalReplacement, state().value.proposal)
        nav.acceptReroute(a)
        nav.dismissReroute(a)
        assertSame(original, nav.state.value.route)
        assertSame(equalReplacement, nav.state.value.proposal)
    }

    @Test fun actionAfterProposalClearsDoesNothing() {
        state().value = state().value.copy(proposal = null)
        nav.acceptReroute(a)
        nav.dismissReroute(a)
        assertSame(original, nav.state.value.route)
        assertNull(nav.state.value.proposal)
    }

    @Suppress("UNCHECKED_CAST")
    private fun state() = field("_state").get(nav) as MutableStateFlow<UiState>
    private fun field(name: String) = NavController::class.java.getDeclaredField(name).apply { isAccessible = true }

    private fun routeAt(lat: Double): Route {
        val line = Polyline(listOf(LatLon(lat, 0.0), LatLon(lat, 0.054)))
        return Route(line, emptyList(), line.lengthMeters, 600.0)
    }
}
