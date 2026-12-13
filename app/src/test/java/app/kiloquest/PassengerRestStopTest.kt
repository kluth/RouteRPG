package app.kiloquest

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.kiloquest.nav.GuidanceState
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.Polyline
import app.kiloquest.nav.PolylineCodec
import app.kiloquest.nav.Route
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PassengerRestStopTest {
    private val route = Route(Polyline(listOf(LatLon(-40.0, -126.0), LatLon(-39.8, -126.0))), emptyList(), 22_239.0, 900.0)
    private var nav: NavController? = null
    private val replies = mutableListOf<Int>()
    private fun guidance(along: Double = 200.0) = GuidanceState(along, 0.0, false, 0, 0.0, 20_000.0, false)

    private fun prepare(adultAllowed: Boolean = true, parent: Boolean = true): Pair<NavController, MutableStateFlow<UiState>> {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val controller = NavController(app).also { nav = it }
        AppNetwork.configure { adultAllowed }
        assertTrue(ServerConfig.save(app.getSharedPreferences("passenger-stop-fixture", 0), "https://passenger.invalid", ""))
        @Suppress("UNCHECKED_CAST")
        val state = field("_state").get(controller) as MutableStateFlow<UiState>
        state.value = state.value.copy(route = route, guidance = guidance(), navigating = true, settings = state.value.settings.copy(avoidTolls = true))
        controller.showParent(parent)
        return controller to state
    }

    private fun field(name: String) = NavController::class.java.getDeclaredField(name).apply { isAccessible = true }

    private fun data(stamp: String = "2024-01-02T03:04:05Z"): String = """{
        "osm3s":{"timestamp_osm_base":"$stamp"},
        "elements":[
          {"lat":-39.95,"lon":-126.0005,"tags":{"highway":"services","name":"Near"}},
          {"lat":-39.89,"lon":-126.0005,"tags":{"highway":"rest_area","name":"Later"}},
          {"lat":-39.97,"lon":-126.0,"tags":{"leisure":"playground","name":"Not a rest area"}},
          {"lat":-40.03,"lon":-126.0,"tags":{"highway":"rest_area","name":"Behind"}}
        ]}"""

    private fun routeReply(request: String, wrongVia: Boolean = false): String {
        val q = JSONObject(request)
        assertFalse(q.has("format"))
        val options = q.getJSONObject("costing_options").getJSONObject("auto")
        assertEquals(0.0, options.getDouble("use_tolls"), 0.0)
        val locations = q.getJSONArray("locations")
        val points = (0 until locations.length()).map { i ->
            locations.getJSONObject(i).let { LatLon(it.getDouble("lat"), it.getDouble("lon")) }
        }
        replies += points.size
        if (points.size == 3) assertEquals(LatLon(-39.95, -126.0005), points[1])
        fun leg(a: LatLon, b: LatLon, km: Double) = JSONObject()
            .put("shape", PolylineCodec.encode(listOf(a, b)))
            .put("summary", JSONObject().put("length", km).put("time", 60))
        val legs = if (points.size == 2) listOf(leg(points[0], points[1], 3.5))
        else {
            val via = if (wrongVia) LatLon(-39.95, -125.98) else points[1]
            listOf(leg(points[0], via, 1.4), leg(via, points[2], 2.8))
        }
        return JSONObject().put("trip", JSONObject().put("summary", JSONObject().put("length", 3.5))
            .put("legs", JSONArray(legs))).toString()
    }

    @After fun cleanup() {
        nav?.let { (field("scope").get(it) as CoroutineScope).cancel() }
        val app = ApplicationProvider.getApplicationContext<Application>()
        ServerConfig.load(app.getSharedPreferences("passenger-stop-fixture-empty", 0))
        AppNetwork.configure { false }
    }

    @Test fun onlyPassengerLookupUsesNearestMappedStopAndValidatedRoadDeltaWithoutChangingNavigation() = runBlocking {
        val (controller, state) = prepare()
        val before = state.value
        val found = controller.inspectPassengerRestStop(route, {
            assertTrue(it.contains("[highway=rest_area]"))
            data()
        }, { routeReply(it) }) as PassengerStopResult.Found
        assertEquals("Near", found.stop.name)
        assertEquals(Instant.parse("2024-01-02T03:04:05Z"), found.osmBase)
        assertEquals(700.0, found.extraMeters!!, 0.001)
        assertEquals(listOf(2, 3), replies)
        assertSame(before, state.value)
        assertNull(state.value.breakProposal)
        assertNull(state.value.breakTarget)
    }

    @Test fun missingOrUnusableProvenanceNeverInventsFreshnessOrADetour() = runBlocking {
        val (controller, _) = prepare()
        val found = controller.inspectPassengerRestStop(route, { data("2199-01-01T00:00:00Z") }, { routeReply(it, wrongVia = true) }) as PassengerStopResult.Found
        assertNull(found.osmBase)
        assertNull(found.extraMeters)
        assertEquals(PassengerStopResult.Unavailable,
            controller.inspectPassengerRestStop(route, { """{"elements":[],"remark":"incomplete"}""" }, { error("must not route") }))
        assertEquals(PassengerStopResult.None,
            controller.inspectPassengerRestStop(route, { """{"elements":[]}""" }, { error("must not route") }))
    }

    @Test fun noSearchOnDriverOrOfflineUnconsentedSurface() = runBlocking {
        val (controller, _) = prepare(parent = false)
        val forbidden: suspend (String) -> String = { error("no network dispatch allowed") }
        var calls = 0
        val observed: suspend (String) -> String = { calls++; forbidden(it) }
        assertEquals(PassengerStopResult.Unavailable, controller.inspectPassengerRestStop(route, observed, observed))
        controller.showParent(true)
        AppNetwork.configure { false }
        assertEquals(PassengerStopResult.Unavailable, controller.inspectPassengerRestStop(route, observed, observed))
        assertEquals(0, calls)
    }

    @Test fun nearbyMappedToiletPreferredButNoServerMeansUnknownExtraDistance() = runBlocking {
        val (controller, _) = prepare()
        val app = ApplicationProvider.getApplicationContext<Application>()
        ServerConfig.load(app.getSharedPreferences("passenger-stop-fixture-empty", 0))
        var sentRoutes = 0
        val body = JSONObject(data())
        body.getJSONArray("elements").put(JSONObject()
            .put("lat", -39.8903).put("lon", -126.0005)
            .put("tags", JSONObject().put("amenity", "toilets")))
        val result = controller.inspectPassengerRestStop(route, { body.toString() }, { sentRoutes++; error("no routing target") })
            as PassengerStopResult.Found
        assertEquals("Later", result.stop.name)
        assertTrue(result.stop.toiletsNearby)
        assertTrue(result.fetchedAt >= result.osmBase!!)
        assertNull(result.extraMeters)
        assertEquals(0, sentRoutes)
    }

    @Test fun changingRoutingPreferencesBeforeSecondResponseRevokesLookupWithoutMutatingRoute() = runBlocking {
        val (controller, state) = prepare()
        val key = controller.passengerStopViewKey(route)
        val result = controller.inspectPassengerRestStop(route, { data() }, {
            val answer = routeReply(it)
            state.value = state.value.copy(settings = state.value.settings.copy(avoidTolls = false))
            answer
        })
        assertEquals(PassengerStopResult.Unavailable, result)
        assertEquals(listOf(2), replies)
        assertNotEquals(key, controller.passengerStopViewKey(route))
        assertSame(route, state.value.route)
        assertNull(state.value.breakProposal)
    }

    @Test fun changedRouteOrAlreadyPassedStopNeverPublishesStaleLookup() = runBlocking {
        val (controller, state) = prepare()
        val replaced = route.copy(line = Polyline(route.line.points))
        assertEquals(PassengerStopResult.Unavailable, controller.inspectPassengerRestStop(route, {
            state.value = state.value.copy(route = replaced)
            data()
        }, { error("route replaced") }))
        assertSame(replaced, state.value.route)
        state.value = state.value.copy(route = route)
        assertEquals(PassengerStopResult.Unavailable, controller.inspectPassengerRestStop(route, { data() }, {
            val answer = routeReply(it)
            if (replies.size == 2) state.value = state.value.copy(guidance = guidance(8_000.0))
            answer
        }))
        assertNull(state.value.breakProposal)
    }
}
