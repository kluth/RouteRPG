package app.kiloquest.nav

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TripRoutePreferencesTest {
    private val start = LatLon(12.0, 31.0)
    private val stops = listOf(LatLon(12.03, 31.1), LatLon(12.15, 31.5))

    @Test fun planningUsesSameExplicitRoadPreferencesAsDriving() {
        for (avoid in listOf(setOf(RouteAvoid.TOLLS), setOf(RouteAvoid.HIGHWAYS),
            setOf(RouteAvoid.FERRIES), RouteAvoid.entries.toSet())) {
            val plan = Json.parseToJsonElement(TripApi.buildRequest(start, stops, "de-DE", avoid)).jsonObject
            val leg = Json.parseToJsonElement(ValhallaApi.buildRouteRequest(start, stops.first(),
                "de-DE", avoid = avoid)).jsonObject
            assertEquals(leg["costing"], plan["costing"])
            assertEquals(leg["costing_options"], plan["costing_options"])
            assertEquals(3, plan.getValue("locations").jsonArray.size)
        }
    }

    @Test fun defaultDoesNotAddPenaltiesOrShortestMode() {
        val plan = Json.parseToJsonElement(TripApi.buildRequest(start, stops, "de-DE")).jsonObject
        assertNull(plan["costing_options"])
        assertNull(plan["shortest"])
    }
}
