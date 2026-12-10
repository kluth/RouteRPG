package app.kiloquest.nav

import org.junit.Assert.*
import org.junit.Test

class BlockedDetourDirectionTest {
    private val line = Polyline(listOf(LatLon(0.0, 0.0), LatLon(0.0, 0.01)))
    private val route = Route(line, emptyList(), line.lengthMeters, 180.0)

    @Test fun nearbyReverseClosureRemainsVisibleButCannotProduceDetourExclusion() {
        val match = match(closure("reverse", 0.0001, 0.00215, 0.002))
        assertEquals(0.0, match.lengthMeters, 0.0)
        val advisor = RerouteAdvisor()
        assertTrue(advisor.isSignificant(match))
        assertNull(advisor.next(listOf(match)))
    }

    @Test fun legitimateShortForwardClosureStaysVisibleWithoutOverclaimingDirection() {
        val match = match(closure("short", 0.0, 0.002, 0.00215))
        assertTrue(match.lengthMeters in 10.0..25.0)
        assertTrue(RerouteAdvisor().isSignificant(match))
        assertNull(RerouteAdvisor().next(listOf(match)))
    }

    @Test fun blockedPointWithDelayDoesNotBypassGuardOrHideNextForwardClosure() {
        val point = match(closure("point", 0.0, 0.002).copy(delayMinutes = 60))
        val forward = match(closure("forward", 0.0, 0.003, 0.0036))
        assertTrue(forward.lengthMeters > 30.0)
        assertEquals(forward, RerouteAdvisor().next(listOf(point, forward)))
    }

    @Test fun longerReverseRemainsUnmatchedAndNonblockedPointDelayPolicyIsUnchanged() {
        val reverse = closure("reverse", 0.0, 0.0026, 0.002)
        assertTrue(IncidentMatcher.match(route, listOf(reverse), 0.0).isEmpty())
        val delay = match(closure("delay", 0.0, 0.002).copy(type = IncidentType.JAM, blocked = false, delayMinutes = 19))
        assertEquals(delay, RerouteAdvisor().next(listOf(delay)))
    }

    private fun match(incident: TrafficIncident) = IncidentMatcher.match(route, listOf(incident), 0.0).single()

    private fun closure(id: String, lat: Double, vararg lon: Double) = TrafficIncident(
        id, IncidentType.CLOSURE, "synthetic", "", "", null, true,
        lon.map { LatLon(lat, it) }, false,
    )
}
