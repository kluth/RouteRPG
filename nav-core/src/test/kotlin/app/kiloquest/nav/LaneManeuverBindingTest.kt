package app.kiloquest.nav

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LaneManeuverBindingTest {
    private val line = Polyline(listOf(LatLon(51.0, 7.0), LatLon(51.002, 7.0), LatLon(51.004, 7.0), LatLon(51.02, 7.0)))

    private fun turn(at: Double, type: Int = 15) =
        Maneuver(type, "Synthetic turn", null, null, emptyList(), at, 120.0)

    private fun route(vararg turns: Maneuver) = Route(line, turns.toList(), line.lengthMeters, 120.0)

    private fun lanes(at: Double) = LaneGuidance(at, listOf(
        Lane(listOf("left"), valid = true, active = true),
        Lane(listOf("right"), valid = false, active = false),
    ))

    private fun fix(route: Route, index: Int, along: Double = 0.0) = GuidanceState(
        along, 0.0, false, index, 0.0, route.lengthMeters - along, false,
    )

    @Test fun laneForSecondCloseTurnDoesNotDecorateOrSpeakForFirstTurn() {
        val route = route(turn(line.cumulative[1], type = 10), turn(line.cumulative[2]), turn(line.lengthMeters, type = 4))
        val secondLanes = lanes(line.cumulative[2])
        val announcer = LaneAnnouncer(route, listOf(secondLanes))
        val guidance = GuidanceEngine(route)
        val normal = AnnouncementPlanner(route)
        val first = guidance.update(line.points.first())
        assertEquals(0, first.nextManeuverIndex)
        assertEquals("Synthetic turn", normal.next(first))
        assertNull(announcer.current(first))
        assertNull(announcer.next(first))

        val second = guidance.update(LatLon(51.0021, 7.0))
        assertEquals(1, second.nextManeuverIndex)
        assertEquals(secondLanes, announcer.current(second))
        assertEquals(secondLanes, announcer.next(second))
        assertNull(announcer.next(second))
        assertEquals(secondLanes, announcer.current(second))
    }

    @Test fun leftmostLaneWithRightArrowCanStillGuideARightTurn() {
        val route = route(turn(180.0, type = 10))
        val row = LaneGuidance(180.0, listOf(
            Lane(listOf("slight right"), valid = true, active = true),
            Lane(listOf("straight"), valid = false, active = false),
        ))
        val a = LaneAnnouncer(route, listOf(row))
        val state = fix(route, 0)
        assertEquals(row, a.current(state))
        assertEquals(LaneHint.LEFT, a.next(state)?.hint())
    }

    @Test fun oppositeFirstArrowSuppressesAdviceForASimpleCardinalTurn() {
        for ((type, opposite, matching) in listOf(Triple(10, "left", "right"), Triple(15, "right", "left"))) {
            val route = route(turn(180.0, type))
            val row = LaneGuidance(180.0, listOf(
                Lane(listOf(opposite, matching), valid = true, active = true),
                Lane(listOf("straight"), valid = false, active = false),
            ))
            val a = LaneAnnouncer(route, listOf(row))
            assertNull(a.current(fix(route, 0)))
            assertNull(a.next(fix(route, 0)))
        }
    }

    @Test fun previousLaneCannotLeakIntoNextManeuver() {
        val route = route(turn(150.0), turn(320.0))
        val first = lanes(150.0)
        val announcer = LaneAnnouncer(route, listOf(first))
        assertEquals(first, announcer.current(fix(route, 0, along = 145.0)))
        assertNull(announcer.current(fix(route, 1, along = 151.5)))
        assertNull(announcer.next(fix(route, 1, along = 151.5)))
    }

    @Test fun nearbyCompetingManeuverBlocksEvenAnExactDistanceMatch() {
        val route = route(turn(160.0, type = 999), turn(170.0))
        val announcer = LaneAnnouncer(route, listOf(lanes(170.0)))
        assertNull(announcer.current(fix(route, 1)))
        assertNull(announcer.next(fix(route, 1)))
    }

    @Test fun ambiguousRowAlsoBlocksAnOtherwiseUniqueRow() {
        val route = route(turn(160.0), turn(180.0))
        val announcer = LaneAnnouncer(route, listOf(lanes(160.0), lanes(170.0)))
        assertNull(announcer.current(fix(route, 0)))
        assertNull(announcer.next(fix(route, 1)))
    }

    @Test fun twoRowsForOneManeuverDoNotChooseOneArbitrarily() {
        val route = route(turn(180.0))
        val announcer = LaneAnnouncer(route, listOf(lanes(179.0), lanes(181.0)))
        assertNull(announcer.current(fix(route, 0)))
        assertNull(announcer.next(fix(route, 0)))
    }

    @Test fun offsetBeyondWindowOrUnknownIndexDoesNotProduceAdvice() {
        val route = route(turn(180.0))
        val outside = LaneAnnouncer(route, listOf(lanes(192.1), lanes(Double.NaN)))
        assertNull(outside.current(fix(route, 0)))
        assertNull(outside.next(fix(route, 0)))
        val boundary = LaneAnnouncer(route, listOf(lanes(192.0)))
        assertEquals(lanes(192.0), boundary.current(fix(route, 0)))
        assertNull(boundary.current(fix(route, -1)))
        assertNull(boundary.next(fix(route, 2)))
    }

    @Test fun offRouteAndArrivalSuppressAdviceWithoutConsumingTheHint() {
        val route = route(turn(180.0))
        val a = LaneAnnouncer(route, listOf(lanes(180.0)))
        val good = fix(route, 0)
        val off = good.copy(isOffRoute = true)
        val arrived = good.copy(arrived = true)
        for (blocked in listOf(off, arrived, good.copy(alongMeters = Double.NaN))) {
            assertNull(a.current(blocked))
            assertNull(a.next(blocked))
        }
        assertEquals(lanes(180.0), a.current(good))
        assertEquals(lanes(180.0), a.next(good))
    }

    @Test fun invalidDirectionsAndSplitRecommendationFallBackToNormalGuidance() {
        val route = route(turn(180.0))
        val valid = Lane(listOf("left"), valid = true, active = true)
        val invalid = Lane(listOf("right"), valid = false, active = false)
        for (row in listOf(
            LaneGuidance(180.0, listOf(valid.copy(indications = listOf("unknown")), invalid)),
            LaneGuidance(180.0, listOf(valid, invalid, valid)),
            LaneGuidance(180.0, listOf(invalid, invalid)),
        )) {
            val a = LaneAnnouncer(route, listOf(row))
            assertNull(a.current(fix(route, 0)))
            assertNull(a.next(fix(route, 0)))
        }
    }
}
