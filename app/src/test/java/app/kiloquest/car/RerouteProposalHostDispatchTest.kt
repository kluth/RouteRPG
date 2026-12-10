package app.kiloquest.car

import android.app.Application
import android.os.Looper
import androidx.car.app.OnDoneCallback
import androidx.car.app.model.OnClickDelegate
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.serialization.Bundleable
import androidx.car.app.testing.ScreenController
import androidx.car.app.testing.TestCarContext
import androidx.lifecycle.Lifecycle
import app.kiloquest.AppNetwork
import app.kiloquest.NavController
import app.kiloquest.RerouteProposal
import app.kiloquest.UiState
import app.kiloquest.publishSyntheticReroute
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.Polyline
import app.kiloquest.nav.Route
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
@OptIn(ExperimentalCoroutinesApi::class)
class RerouteProposalHostDispatchTest {
    private val scheduler = TestCoroutineScheduler()
    private lateinit var context: TestCarContext
    private lateinit var nav: NavController
    private lateinit var screen: NavScreen
    private lateinit var state: MutableStateFlow<UiState>
    private val original = routeAt(0.0)
    private lateinit var a: RerouteProposal
    private lateinit var b: RerouteProposal

    @Before fun arrange() {
        Dispatchers.setMain(StandardTestDispatcher(scheduler))
        val owner = Thread.currentThread()
        AppNetwork.configure { Thread.currentThread() === owner }
        val app = RuntimeEnvironment.getApplication()
        context = TestCarContext.createCarContext(app)
        context.lifecycleOwner.registry.currentState = Lifecycle.State.RESUMED
        nav = NavController(app)
        @Suppress("UNCHECKED_CAST")
        state = field("_state") as MutableStateFlow<UiState>
        state.value = state.value.let { it.copy(
            route = original, navigating = true,
            settings = it.settings.copy(weatherHints = false, naviVoice = false),
        ) }
        a = publishSyntheticReroute(nav, state, "A", routeAt(0.05))
        val map = CarMapView(context, nav) { true }
        screen = NavScreen(context, nav, map) { true }
        ScreenController(screen).moveToState(Lifecycle.State.RESUMED)
        scheduler.runCurrent()
        assertTrue(screen.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }

    @After fun cleanup() {
        try {
            if (::context.isInitialized) context.lifecycleOwner.registry.currentState = Lifecycle.State.DESTROYED
            if (::nav.isInitialized) (field("scope") as CoroutineScope).cancel()
            scheduler.runCurrent()
        } finally {
            Dispatchers.resetMain()
            AppNetwork.configure { false }
        }
    }

    @Test fun delayedAcceptIsAckedWithoutInstallingTheReplacement() {
        val old = captureAction(0)
        val before = replaceWithB()
        dispatch(old)
        assertSame(before, state.value)
        assertSame(original, state.value.route)
        assertSame(b, state.value.proposal)

        val fresh = captureAction(0)
        dispatch(fresh)
        assertSame(b.route, state.value.route)
        assertNull(state.value.proposal)
    }

    @Test fun delayedDismissIsAckedWithoutDismissingTheReplacement() {
        val old = captureAction(1)
        val before = replaceWithB()
        dispatch(old)
        assertSame(before, state.value)
        assertSame(original, state.value.route)
        assertSame(b, state.value.proposal)

        val fresh = captureAction(1)
        dispatch(fresh)
        assertSame(original, state.value.route)
        assertNull(state.value.proposal)
    }

    @Test fun delayedAcceptOfSameVisibleAIsAckedButCannotInstallAfterIncidentWithdrawal() {
        val old = captureAction(0)
        state.value = state.value.copy(incidents = emptyList())
        val before = state.value
        assertSame(a, before.proposal)
        dispatch(old)
        assertSame(before, state.value)
        assertSame(original, state.value.route)
    }

    private fun replaceWithB(): UiState {
        assertSame(a, state.value.proposal)
        b = publishSyntheticReroute(nav, state, "B", routeAt(0.10))
        assertSame(b, state.value.proposal)
        return state.value
    }

    private fun captureAction(index: Int): OnClickDelegate {
        val template = screen.onGetTemplate() as NavigationTemplate
        val actions = checkNotNull(template.actionStrip).actions
        assertEquals(2, actions.size)
        return checkNotNull(actions[index].onClickDelegate)
    }

    private fun dispatch(delegate: OnClickDelegate) {
        var successes = 0
        var failures = 0
        var startedAtAck = false
        delegate.sendClick(object : OnDoneCallback {
            override fun onSuccess(response: Bundleable?) {
                successes++
                startedAtAck = screen.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            }
            override fun onFailure(response: Bundleable) { failures++ }
        })
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("AndroidX host event acknowledged once", 1, successes)
        assertEquals("AndroidX host event did not fail", 0, failures)
        assertTrue("screen still STARTED at ACK", startedAtAck)
    }

    private fun field(name: String): Any = checkNotNull(NavController::class.java.getDeclaredField(name)
        .apply { isAccessible = true }.get(nav))

    private fun routeAt(lat: Double): Route {
        val line = Polyline(listOf(LatLon(lat, 0.0), LatLon(lat, 0.054)))
        return Route(line, emptyList(), line.lengthMeters, 600.0)
    }
}
