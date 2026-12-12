package app.kiloquest

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.NavIntents
import app.kiloquest.nav.PolylineCodec
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.yield
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/** Local controller-order QA. No socket, live provider, environment setting, or global network state mutation. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class OrdinaryRouteLatestRequestTest {
    private val from = LatLon(-46.012313, -125.998263)
    private val intentDest = LatLon(-45.998271, -125.912753)
    private val manualDest = LatLon(-45.987654, -125.891023)
    private val sent = mutableListOf<JSONObject>()
    private var malformed = false
    private var holdConsumed = false
    private val gate = CompletableDeferred<Unit>()
    private val gateB = CompletableDeferred<Unit>()
    private var holdB = false
    private var holdA = false
    private var failA = false
    private lateinit var nav: NavController
    private lateinit var state: MutableStateFlow<UiState>

    private suspend fun reply(json: String): String {
        // Even a quick callback is asynchronous at the controller/transport boundary.
        yield()
        val request = JSONObject(json)
        val points = request.getJSONArray("locations")
        check(points.length() == 2)
        fun at(i: Int) = points.getJSONObject(i).let { LatLon(it.getDouble("lat"), it.getDouble("lon")) }
        check(at(0) == from)
        val goal = at(1)
        check(goal == intentDest || goal == manualDest)
        sent += request
        val native = !request.has("format")
        if (holdA && goal == intentDest && native && !holdConsumed) {
            holdConsumed = true
            gate.await()
        }
        if (holdB && goal == manualDest && native) gateB.await()
        return when {
            (failA && goal == intentDest && native) || malformed ->
                """{"trip":{"status":0,"legs":[{"shape":"?"}]}}"""
            !native -> {
                check(request.getString("format") == "osrm")
                """{"routes":[{"legs":[]}]}"""
            }
            else -> JSONObject()
                .put("trip", JSONObject().put("status", 0)
                    .put("summary", JSONObject().put("length", 2.0).put("time", 120.0))
                    .put("legs", JSONArray().put(JSONObject()
                        .put("shape", PolylineCodec.encode(listOf(from, goal))))))
                .toString()
        }
    }

    @Before fun arrange() {
        // The default offline gate must be intact for all unrelated advisory work.
        assertFalse(AppNetwork.allowed)
        val app = ApplicationProvider.getApplicationContext<Application>()
        nav = NavController(app, OrdinaryRoutingAccess({ true }, { true }, ::reply))
        @Suppress("UNCHECKED_CAST")
        state = field("_state").get(nav) as MutableStateFlow<UiState>
        state.value = state.value.copy(position = from, settings = state.value.settings.copy(
            weatherHints = false, naviVoice = false, cloudVoice = false))
    }

    @After fun cleanup() {
        if (::nav.isInitialized) (field("scope").get(nav) as CoroutineScope).cancel()
    }

    @Test fun oldSuccessCannotReplaceNewSuccess() {
        holdA=true
        val a=select("A",intentDest)
        awaitState { sent.size==1 }
        val b=select("B",manualDest)
        awaitState { b.isCompleted }
        assertEquals(manualDest,nav.state.value.route?.line?.points?.last())
        val bRoute=nav.state.value.route
        val bEngine=field("engine").get(nav)
        gate.complete(Unit)
        awaitState { a.isCompleted }
        assertEquals("B",nav.state.value.destination?.name)
        assertSame(bRoute,nav.state.value.route)
        assertSame(bEngine,field("engine").get(nav))
        assertNull(nav.state.value.error)
    }

    @Test fun oldFailureCannotSetErrorAfterNewSuccess() {
        holdA=true
        failA=true
        val a=select("A",intentDest)
        awaitState { sent.size==1 }
        val b=select("B",manualDest)
        awaitState { b.isCompleted }
        assertEquals(manualDest,nav.state.value.route?.line?.points?.last())
        gate.complete(Unit)
        awaitState { a.isCompleted }
        assertNull(nav.state.value.error)
        assertFalse(nav.state.value.busy)
        assertFalse(nav.state.value.navigating)
    }

    @Test fun latestFailureLeavesOriginalGuidanceAndRejectsOldSuccess() {
        val previous=select("original",manualDest)
        awaitState { previous.isCompleted }
        val originalRoute=requireNotNull(nav.state.value.route)
        val originalEngine=field("engine").get(nav)
        val g=app.kiloquest.nav.GuidanceState(100.0,0.0,false,0,50.0,1900.0,false)
        state.value=state.value.copy(navigating=true,guidance=g)
        sent.clear()
        holdA=true
        val a=select("A",intentDest)
        awaitState { sent.size==1 }
        malformed=true
        val b=select("B",manualDest)
        awaitState { b.isCompleted }
        assertEquals(R.string.error_route,nav.state.value.error)
        assertSame(originalRoute,nav.state.value.route)
        malformed=false
        gate.complete(Unit)
        awaitState { a.isCompleted }
        assertSame(originalRoute,nav.state.value.route)
        assertSame(originalEngine,field("engine").get(nav))
        assertSame(g,nav.state.value.guidance)
        assertTrue(nav.state.value.navigating)
        assertEquals(R.string.error_route,nav.state.value.error)
    }

    @Test fun identicalDestinationSelectedAgainOwnsResultRatherThanOldA() {
        holdA=true
        val a1=select("A",intentDest)
        awaitState { sent.size==1 }
        val b=select("B",manualDest)
        awaitState { b.isCompleted }
        val a2=select("A",intentDest)
        awaitState { a2.isCompleted }
        val winningRoute=requireNotNull(nav.state.value.route)
        assertEquals(intentDest,winningRoute.line.points.last())
        gate.complete(Unit)
        awaitState { a1.isCompleted }
        assertSame(winningRoute,nav.state.value.route)
    }

    @Test fun oldAutostartIntentDoesNotStartNewManualPreview() {
        holdA=true
        val a=requestJob {
            nav.handleIntent(NavIntents.ACTION_NAVIGATE_AUTO,
                "geo:${intentDest.lat},${intentDest.lon}?intent=navigation")
        }
        awaitState { sent.size==1 }
        val b=select("B",manualDest)
        awaitState { b.isCompleted }
        assertEquals(manualDest,nav.state.value.route?.line?.points?.last())
        gate.complete(Unit)
        awaitState { a.isCompleted }
        assertFalse(nav.state.value.navigating)
        assertEquals(manualDest,nav.state.value.route?.line?.points?.last())
    }

    @Test fun oldFailureCannotSetErrorOrClearBusyWhileLatestRequestIsPending() =
        assertOldResultCannotFinishNewPendingRequest(true)

    @Test fun oldSuccessCannotInstallRouteOrClearBusyWhileLatestRequestIsPending() =
        assertOldResultCannotFinishNewPendingRequest(false)

    private fun assertOldResultCannotFinishNewPendingRequest(oldFails: Boolean) {
        holdA=true
        holdB=true
        failA=oldFails
        val a=select("A",intentDest)
        awaitState { sent.size==1 }
        val b=select("B",manualDest)
        awaitState { sent.size==2 && nav.state.value.busy }
        gate.complete(Unit)
        awaitState { a.isCompleted }
        assertFalse(b.isCompleted)
        assertTrue(nav.state.value.busy)
        assertNull(nav.state.value.error)
        assertNull(nav.state.value.route)
        gateB.complete(Unit)
        awaitState { b.isCompleted }
        assertEquals(manualDest,nav.state.value.route?.line?.points?.last())
        assertFalse(nav.state.value.busy)
        assertNull(nav.state.value.error)
    }

    @Test fun currentAutostartIntentStillStartsItsOwnRoute() {
        nav.handleIntent(NavIntents.ACTION_NAVIGATE_AUTO,
            "geo:${intentDest.lat},${intentDest.lon}?intent=navigation")
        awaitState { sent.size==2 && nav.state.value.navigating }
        assertEquals(intentDest,nav.state.value.route?.line?.points?.last())
        assertNull(nav.state.value.error)
    }

    private fun select(name:String, point:LatLon) = requestJob { nav.selectPlace(Place(name,point)) }

    private fun requestJob(start:()->Unit): Job {
        val scope=field("scope").get(nav) as CoroutineScope
        val owner=requireNotNull(scope.coroutineContext[Job])
        val before=owner.children.toSet()
        start()
        return owner.children.filter { it !in before }.last()
    }

    private fun awaitState(done: ()->Boolean) {
        val deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(12)
        do {
            shadowOf(Looper.getMainLooper()).idle()
            if(done()) return
            Thread.sleep(5)
        } while(System.nanoTime()<deadline)
        fail("No expected local route result; request count=${sent.size}, error=${nav.state.value.error}")
    }
    private fun field(name: String)=NavController::class.java.getDeclaredField(name).apply { isAccessible=true }
}
