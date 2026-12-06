package app.kiloquest.nav

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Regressionstests fuer die Fuehrung bei schlechten oder verspaeteten GPS-Fixes (Issue #5).
 * Strecke: ca. 1,1 km nach Osten, Wende, zurueck auf einer parallelen Fahrbahn 30 m weiter noerdlich (Doppelfahrbahn / Hin- und Rueckweg).
 */
class GuidanceRobustnessTest {
    private val outLat = 50.0
    private val backLat = 50.00027 // ca. 30 m noerdlich

    private fun out(i: Int) = LatLon(outLat, 8.0 + i * 0.001)
    private fun back(i: Int) = LatLon(backLat, 8.0 + i * 0.001)

    private fun route(): Route {
        val pts = (0..16).map { out(it) } + (15 downTo 0).map { back(it) }
        val line = Polyline(pts)
        val m = listOf(
            Maneuver(1, "Fahre los", null, null, emptyList(), 0.0, 1000.0),
            Maneuver(13, "Wenden", null, null, emptyList(), line.cumulative[16], 1000.0),
            Maneuver(4, "Ziel erreicht", null, null, emptyList(), line.lengthMeters, 0.0),
        )
        return Route(line, m, line.lengthMeters, 240.0)
    }

    @Test fun singleOutlierNextToTheReturnLegDoesNotSkipAhead() {
        val g = GuidanceEngine(route())
        for (i in 3..6) g.update(out(i))
        val before = g.update(out(7))
        // Ausreisser: 60 m noerdlich der Hinfahrt, aber nur 30 m von der Rueckfahrbahn entfernt
        val outlier = g.update(LatLon(50.00054, 8.0 + 7 * 0.001))
        assertTrue(outlier.alongMeters < before.alongMeters + 150, "Fortschritt sprang auf ${outlier.alongMeters} (vorher ${before.alongMeters})")
        assertEquals(1, outlier.nextManeuverIndex, "Wende muss noch voraus liegen")
        val after = g.update(out(8))
        assertTrue(after.alongMeters in before.alongMeters..(before.alongMeters + 150))
        assertEquals(1, after.nextManeuverIndex)
        assertFalse(after.isOffRoute)
    }

    @Test fun sustainedFixesOnTheLaterSectionAreAcceptedAfterConfirmation() {
        val g = GuidanceEngine(route())
        for (i in 3..5) g.update(out(i))
        // Tatsaechlich schon auf dem Rueckweg: Die Gesamtpruefung laeuft nur bei jedem 5. Fix, danach braucht es 3 passende Fixes
        // (Verzoegerung hoechstens ca. 8 Sekunden bei 1 Fix/s), dann gilt der neue Abschnitt.
        var s = g.update(back(12))
        for (i in 11 downTo 3) s = g.update(back(i))
        assertTrue(s.alongMeters > 1_100, "Sprung wurde nie bestaetigt: ${s.alongMeters}")
        assertFalse(s.isOffRoute)
    }

    @Test fun olderFixNeverMovesProgressBackwards() {
        val g = GuidanceEngine(route())
        for (i in 0..8) g.update(out(i))
        val ahead = g.update(out(8))
        val late = g.update(out(5)) // verspaeteter aelterer Fix
        assertTrue(late.alongMeters >= ahead.alongMeters, "vorher ${ahead.alongMeters}, spaeter ${late.alongMeters}")
        assertEquals(ahead.nextManeuverIndex, late.nextManeuverIndex, "vorher ${ahead.alongMeters} (${ahead.nextManeuverIndex}), spaeter ${late.alongMeters} (${late.nextManeuverIndex}), Wende bei ${route().maneuvers[1].atMeters}")
    }

    @Test fun progressIsMonotonicOverAMixedSequence() {
        val g = GuidanceEngine(route())
        var last = 0.0
        val seq = listOf(out(1), out(2), LatLon(50.00054, 8.002), out(3), out(2), out(4), out(5), LatLon(50.0006, 8.005), out(6))
        for (p in seq) {
            val s = g.update(p)
            assertTrue(s.alongMeters >= last, "Fortschritt fiel von $last auf ${s.alongMeters}")
            last = s.alongMeters
        }
    }
}
