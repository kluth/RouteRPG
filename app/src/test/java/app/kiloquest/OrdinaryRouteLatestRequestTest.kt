package app.kiloquest

import android.app.Application
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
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

    @Test fun stopDiscardsLateOrdinaryAutostartSuccessWithoutReplacement() {
        val pending = startAndHoldCoordinateIntent()
        nav.stopNavigation()
        assertNull(nav.state.value.route)
        assertNull(nav.state.value.destination)
        assertFalse(nav.state.value.navigating)
        gate.complete(Unit)
        awaitState { pending.isCompleted }
        val resurrected = nav.state.value
        val details = "navigating=${resurrected.navigating}, destination=${resurrected.destination}, " +
            "enginePresent=${field("engine").get(nav) != null}"
        assertNull("Stopped route must not be installed again ($details)", resurrected.route)
        assertNull(nav.state.value.destination)
        assertFalse(nav.state.value.navigating)
        assertNull(field("engine").get(nav))
        assertNull(nav.state.value.error)
    }

    @Test fun stopDiscardsLateOrdinaryAutostartErrorWithoutReplacement() {
        failA = true
        val pending = startAndHoldCoordinateIntent()
        nav.stopNavigation()
        gate.complete(Unit)
        awaitState { pending.isCompleted }
        assertNull(nav.state.value.route)
        assertNull(nav.state.value.destination)
        assertFalse(nav.state.value.navigating)
        assertNull("A revoked calculation must not report a route error; " +
            "isRouteCalculationError=${nav.state.value.error == R.string.error_route}", nav.state.value.error)
        assertFalse(nav.state.value.busy)
    }

    @Test fun stopClearsPendingOrdinaryLoadingBeforeTransportReturns() {
        val pending = startAndHoldCoordinateIntent()
        nav.stopNavigation()
        assertFalse(pending.isCompleted)
        assertFalse("Stop owns transient route loading immediately", nav.state.value.busy)
    }

    @Test fun stopThenFreshExplicitManualRequestCanStillPreview() {
        val pending = startAndHoldCoordinateIntent()
        nav.stopNavigation()
        val manual = select("B", manualDest)
        awaitState { manual.isCompleted }
        val fresh = requireNotNull(nav.state.value.route)
        gate.complete(Unit)
        awaitState { pending.isCompleted }
        assertSame(fresh, nav.state.value.route)
        assertEquals(manualDest, nav.state.value.route?.line?.points?.last())
        assertFalse(nav.state.value.navigating)
        assertFalse(nav.state.value.busy)
        assertNull(nav.state.value.error)
    }

    @Test fun stopPreservesActualSearchLoadingWhileRevokingTheOrdinaryRoute() {
        val pending = startAndHoldCoordinateIntent()
        val owner = Thread.currentThread()
        val mayReject = java.util.concurrent.CountDownLatch(1)
        val enteredDeniedIo = java.util.concurrent.CountDownLatch(1)
        // Keep the actual search suspended at the normal IO permission boundary.
        // The predicate never authorizes traffic, and is restored even on assertion failure.
        AppNetwork.configure {
            if (Thread.currentThread() !== owner) {
                enteredDeniedIo.countDown()
                check(mayReject.await(20, java.util.concurrent.TimeUnit.SECONDS))
            }
            false
        }
        try {
            val search = requestJob { nav.search("synthetic local search") }
            awaitState { enteredDeniedIo.count == 0L }
            assertFalse(search.isCompleted)
            nav.stopNavigation()
            assertTrue("Unrelated destination search owns loading", nav.state.value.busy)
            assertFalse(nav.state.value.navigating)
            assertFalse(pending.isCompleted)
            mayReject.countDown()
            awaitState { search.isCompleted && !nav.state.value.busy && nav.state.value.error == R.string.error_search }
            gate.complete(Unit)
            awaitState { pending.isCompleted }
            assertNull(nav.state.value.route)
            assertFalse(nav.state.value.navigating)
            assertEquals("Late ordinary response cannot replace the search result state",
                R.string.error_search, nav.state.value.error)
        } finally {
            mayReject.countDown()
            AppNetwork.configure { false }
        }
    }

    @Test fun naturalArrivalPreservesDeliberateManualReplacementAlreadyInFlight() {
        val first = select("A", manualDest)
        awaitState { first.isCompleted }
        val installedA = requireNotNull(nav.state.value.route)
        assertEquals(manualDest, installedA.line.points.last())
        nav.startNavigation()
        assertTrue(nav.state.value.navigating)
        sent.clear()
        holdA = true
        val pendingB = select("B", intentDest)
        awaitState { sent.size == 1 && nav.state.value.busy }
        assertSame(installedA, nav.state.value.route)
        val owner = Thread.currentThread()
        AppNetwork.configure { Thread.currentThread() === owner }
        try {
            val listener = field("listener").get(nav) as LocationListener
            for (point in listOf(from, manualDest)) {
                listener.onLocationChanged(Location(LocationManager.GPS_PROVIDER).apply {
                    latitude = point.lat
                    longitude = point.lon
                    accuracy = 8f
                    speed = 3f
                    elapsedRealtimeNanos = android.os.SystemClock.elapsedRealtimeNanos()
                })
            }
            assertFalse("Original guidance ends on genuine arrival", nav.state.value.navigating)
            assertNull(nav.state.value.route)
            assertTrue("Deliberate replacement is still loading", nav.state.value.busy)
        } finally {
            AppNetwork.configure { false }
        }
        gate.complete(Unit)
        awaitState { pendingB.isCompleted }
        val previewB = requireNotNull(nav.state.value.route)
        assertEquals(intentDest, previewB.line.points.last())
        assertFalse(nav.state.value.navigating)
        assertFalse(nav.state.value.busy)
        assertNull(nav.state.value.error)
    }

    private fun startAndHoldCoordinateIntent(): Job {
        val initial = select("already navigating", manualDest)
        awaitState { initial.isCompleted }
        nav.startNavigation()
        assertTrue(nav.state.value.navigating)
        sent.clear()
        holdA = true
        val pending = requestJob {
            nav.handleIntent(NavIntents.ACTION_NAVIGATE_AUTO,
                "geo:${intentDest.lat},${intentDest.lon}?intent=navigation")
        }
        awaitState { sent.size == 1 && nav.state.value.busy }
        return pending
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
