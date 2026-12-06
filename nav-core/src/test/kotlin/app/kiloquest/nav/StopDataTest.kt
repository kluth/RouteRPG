package app.kiloquest.nav

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StopDataTest {
    private val route = Route(
        Polyline((0..40).map { LatLon(50.0 + it * 0.001, 8.0) }),
        listOf(Maneuver(1, "Start", null, null, emptyList(), 0.0, 4000.0), Maneuver(4, "Ziel", null, null, emptyList(), 4400.0, 0.0)),
        4400.0, 300.0,
    )

    private fun el(id: Int, lat: Double, lon: Double, tags: String) = """{"type":"node","id":$id,"lat":$lat,"lon":$lon,"tags":{$tags}}"""
    private fun body(vararg e: String, osm3s: String = "") = """{$osm3s"elements":[${e.joinToString(",")}]}"""

    @Test fun osmBaseTimeIsReadWhenPresent() {
        val b = body(osm3s = """"osm3s":{"timestamp_osm_base":"2026-12-06T12:00:00Z","copyright":"x"},""")
        assertEquals(java.time.Instant.parse("2026-12-06T12:00:00Z").toEpochMilli(), StopData.osmBaseMillis(b))
    }

    @Test fun osmBaseTimeUnknownWhenMissingOrBroken() {
        assertNull(StopData.osmBaseMillis(body()))
        assertNull(StopData.osmBaseMillis("kaputt"))
        assertNull(StopData.osmBaseMillis("""{"osm3s":{"timestamp_osm_base":"gestern"},"elements":[]}"""))
    }

    @Test fun storedAfter24HoursOfflinePackOrNoTime() {
        val t = 1_000_000_000_000L
        assertFalse(StopData.isStored(t, t + 3_600_000))
        assertFalse(StopData.isStored(t, t + StopData.STORED_AFTER_MS))
        assertTrue(StopData.isStored(t, t + StopData.STORED_AFTER_MS + 1))
        assertTrue(StopData.isStored(t, t + 1000, fromOfflinePack = true))
        assertTrue(StopData.isStored(0, t))
    }

    @Test fun wcKnownOnlyWithExplicitEvidence() {
        val stops = RestStops.parse(
            body(
                el(1, 50.010, 8.0003, """"highway":"rest_area","name":"Mit Tag","toilets":"yes""""),
                el(2, 50.020, 8.0003, """"highway":"rest_area","name":"Nah","check_date":"2026-11-02""""),
                el(3, 50.0201, 8.0003, """"amenity":"toilets""""), // ca. 11 m neben "Nah"
                el(4, 50.030, 8.0003, """"highway":"rest_area","name":"Ohne""""),
                el(5, 50.0305, 8.0003, """"amenity":"toilets""""), // ca. 55 m neben "Ohne"? -> bekannt
                el(6, 50.035, 8.0003, """"highway":"rest_area","name":"Weit""""),
                el(7, 50.0364, 8.0003, """"amenity":"toilets""""), // ca. 155 m: nah genug fuer "toiletsNearby", aber nicht fuer "bekannt"
            ),
            route, 0.0, 4400.0,
        )
        fun s(name: String) = stops.first { it.name == name }
        assertTrue(s("Mit Tag").wcKnown)
        assertTrue(s("Nah").wcKnown)
        assertEquals("2026-11-02", s("Nah").checkDate)
        assertTrue(s("Ohne").wcKnown) // WC unter 100 m
        assertFalse(s("Weit").wcKnown)
        assertTrue(s("Weit").toiletsNearby) // Wertung bleibt wie vorher
        assertNull(s("Mit Tag").checkDate)
    }

    @Test fun invalidCheckDateIsDropped() {
        val stops = RestStops.parse(body(el(1, 50.010, 8.0003, """"highway":"rest_area","name":"X","check_date":"letzten Sommer"""")), route, 0.0, 4400.0)
        assertNull(stops.single().checkDate)
    }

    @Test fun detourMinutesAtLeastOne() {
        val s = RestStop(StopKind.REST_AREA, null, LatLon(50.0, 8.0), 1000.0, 30.0, false, false)
        assertEquals(1, s.detourMinutes)
        assertEquals(3, s.copy(offsetMeters = 1000.0).detourMinutes) // 2 km bei 40 km/h = 3 min
    }

    @Test fun operatorDataCountsAsKnownWcOnlyWithToiletFeature() {
        val ts = listOf(
            ToiletStop(ToiletKind.REST_AREA, "A", LatLon(50.01, 8.0003), features = setOf(StopFeature.TOILET)),
            ToiletStop(ToiletKind.REST_AREA, "B", LatLon(50.02, 8.0003), features = emptySet()),
        )
        val rs = AutobahnRestAreas.toRestStops(ts, route, 0.0, 4400.0)
        assertTrue(rs.first { it.name == "A" }.wcKnown)
        assertFalse(rs.first { it.name == "B" }.wcKnown)
    }
}
