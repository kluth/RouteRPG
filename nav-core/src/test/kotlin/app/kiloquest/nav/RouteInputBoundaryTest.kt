package app.kiloquest.nav

import kotlin.test.*

class RouteInputBoundaryTest {
    private val start = LatLon(11.0, 22.0)
    private val seam = LatLon(11.01, 22.0)
    private val end = LatLon(11.02, 22.0)
    private fun leg(a: LatLon, b: LatLon, turn: Boolean = false): Route {
        val line = Polyline(listOf(a, b))
        val startM = Maneuver(1, "Depart", null, null, emptyList(), 0.0, line.lengthMeters)
        val endM = Maneuver(4, "Arrive", null, null, emptyList(), line.lengthMeters, 0.0)
        val middle = Maneuver(10, "Turn", null, null, emptyList(), line.lengthMeters / 2, 0.0)
        return Route(line, if (turn) listOf(startM, middle, endM) else listOf(startM, endM), line.lengthMeters, 60.0)
    }

    @Test fun rejectsDisconnectedViaInsteadOfInventingGeometry() {
        assertFailsWith<IllegalArgumentException> {
            RouteMerge.merge(listOf(leg(start,seam), leg(LatLon(11.011,22.0),end)), "Via")
        }
    }

    @Test fun matchingViaRetainsAnchorAndLaterManeuvers() {
        val first = leg(start,seam)
        val second = leg(seam,end,true)
        val merged = RouteMerge.merge(listOf(first,second), "Via")
        assertEquals(listOf(start,seam,end), merged.route.line.points)
        assertEquals(listOf(first.line.lengthMeters), merged.waypointsAlong)
        assertEquals(listOf("Depart","Via","Turn","Arrive"), merged.route.maneuvers.map { it.instruction })
        assertEquals(first.line.lengthMeters + second.line.lengthMeters / 2, merged.route.maneuvers[2].atMeters, 1e-8)
    }

    private fun pack(shape: String)=OfflinePack(id="test",name="test",destinationName="test",createdDay=1,
        shape=shape,lengthMeters=1000.0,durationSeconds=60.0)

    @Test fun rejectsCorruptOfflinePolylineEvenWhenJsonIsReadable() {
        val encoded=PolylineCodec.encode(listOf(start,end))
        val bad=listOf(encoded.dropLast(1), " " + encoded.drop(1), "_".repeat(7) + encoded,
            PolylineCodec.encode(listOf(start)), PolylineCodec.encode(listOf(start,start)),
            PolylineCodec.encode(listOf(start,LatLon(92.0,22.0))), PolylineCodec.encode(listOf(start,LatLon(11.0,181.0))),
            PolylineCodec.encode(listOf(LatLon(10.0,180.0),LatLon(10.0,-180.0))))
        for (shape in bad) {
            val decoded=assertNotNull(OfflinePackCodec.decode(OfflinePackCodec.encode(pack(shape))))
            assertFailsWith<IllegalArgumentException> { OfflinePackCodec.route(decoded) }
        }
    }

    @Test fun keepsRepeatedInteriorPointsAndDateline() {
        val standard=listOf(start,seam,seam,end)
        val dateline=listOf(LatLon(10.0,179.999),LatLon(10.0,-179.999))
        for (path in listOf(standard,dateline)) {
            val restored=OfflinePackCodec.route(pack(PolylineCodec.encode(path)))
            assertEquals(path,restored.line.points)
            assertTrue(restored.line.lengthMeters > 0.0)
        }
    }
}
