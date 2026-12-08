package app.kiloquest

import android.app.Application
import android.content.Context
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.PolylineCodec
import app.kiloquest.nav.RouteAvoid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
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
class SavedPlanRoutePreferencesTest {
    private val source = LatLon(12.0, 31.0)
    private val stay = LatLon(12.004, 31.006)
    private val target = LatLon(12.013, 31.01)
    private val requests = mutableListOf<JSONObject>()
    private lateinit var app: Application
    private lateinit var nav: NavController
    private lateinit var state: MutableStateFlow<UiState>
    private var afterFirstRequest: () -> Unit = {}

    @Suppress("UNCHECKED_CAST")
    @Before fun arrange() {
        // The existing controller injection intercepts the route calls. Deny unrelated real transport.
        AppNetwork.configure { false }
        app = RuntimeEnvironment.getApplication()
        ServerConfig.save(app.getSharedPreferences("qa_saved_plan_route", Context.MODE_PRIVATE),
            "https://routing.invalid", "")
        nav = NavController(app) { body ->
            val request = JSONObject(body)
            requests += request
            if (requests.size == 1) afterFirstRequest()
            val legs = if (request.getJSONArray("locations").length() == 3)
                listOf(leg(source, stay, 360), leg(stay, target, 360))
            else listOf(leg(source, target, 600))
            JSONObject().put("trip", JSONObject()
                .put("status", 0)
                .put("summary", JSONObject().put("length", 2).put("time", if (legs.size == 2) 720 else 600))
                .put("legs", JSONArray(legs))).toString()
        }
        state = field("_state").get(nav) as MutableStateFlow<UiState>
        nav.newPlan()
        nav.setPlanPlace(Place("Synthetic start", source), asOrigin = true)
        nav.setPlanPlace(Place("Synthetic destination", target), asOrigin = false)
    }

    @After fun cleanup() {
        AppNetwork.configure { false }
        if (::nav.isInitialized) (field("scope").get(nav) as CoroutineScope).cancel()
        if (::app.isInitialized) ServerConfig.load(app.getSharedPreferences("qa_reset_saved_plan_route", Context.MODE_PRIVATE))
    }

    @Test fun viaAndDirectKeepTheSameDurableSnapshotEvenIfPreferencesChangeBetweenCalls() {
        nav.addPlanStay(Place("Synthetic booking", stay))
        state.value = state.value.copy(settings = state.value.settings.copy(
            avoidHighways = true, avoidFerries = true, avoidTolls = false,
        ))
        field("oneOffAvoid").set(nav, setOf(RouteAvoid.TOLLS))
        afterFirstRequest = {
            state.value = state.value.copy(settings = state.value.settings.copy(
                avoidHighways = false, avoidFerries = false, avoidTolls = true,
            ))
        }

        nav.calculatePlan()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        assertEquals(listOf(3, 2), requests.map { it.getJSONArray("locations").length() })
        requests.forEach {
            val auto = it.getJSONObject("costing_options").getJSONObject("auto")
            assertEquals(0.0, auto.getDouble("use_highways"), 0.0)
            assertEquals(0.0, auto.getDouble("use_ferry"), 0.0)
            assertFalse(auto.has("use_tolls"))
        }
        val result = checkNotNull(state.value.planResult)
        assertNull(result.error)
        assertEquals(2, result.legRoutes.size)
        assertEquals(2, result.extraMinutes)
    }

    @Test fun noStayMakesOneRequestAndDoesNotInheritAnIntentOnlyAvoid() {
        state.value = state.value.copy(settings = state.value.settings.copy(
            avoidHighways = false, avoidFerries = false, avoidTolls = false,
        ))
        field("oneOffAvoid").set(nav, setOf(RouteAvoid.HIGHWAYS))

        nav.calculatePlan()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        assertEquals(2, requests.single().getJSONArray("locations").length())
        assertFalse(requests.single().has("costing_options"))
        val result = checkNotNull(state.value.planResult)
        assertNull(result.error)
        assertEquals(1, result.legRoutes.size)
        assertNull(result.extraMinutes)
    }

    private fun leg(a: LatLon, b: LatLon, seconds: Int) = JSONObject()
        .put("shape", PolylineCodec.encode(listOf(a, b)))
        .put("summary", JSONObject().put("length", 1).put("time", seconds))

    private fun field(name: String) = NavController::class.java.getDeclaredField(name).apply { isAccessible = true }
}

