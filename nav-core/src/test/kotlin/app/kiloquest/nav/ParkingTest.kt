package app.kiloquest.nav

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ParkingTest {
    private val here = LatLon(50.1, 8.6)

    @Test fun accuracyIsNeverFakedWithoutAFreshFix() {
        assertEquals(ParkingAccuracy.GOOD, Parking.assess(12.0, 1_000))
        assertEquals(ParkingAccuracy.GOOD, Parking.assess(50.0, 1_000)) // genau an der Schwelle
        assertEquals(ParkingAccuracy.WEAK, Parking.assess(50.1, 1_000))
        assertEquals(ParkingAccuracy.NONE, Parking.assess(null, 1_000)) // Geraet meldet keine Genauigkeit
        assertEquals(ParkingAccuracy.NONE, Parking.assess(10.0, null)) // kein Fix
        assertEquals(ParkingAccuracy.NONE, Parking.assess(10.0, 30_001)) // Fix zu alt
        assertEquals(ParkingAccuracy.NONE, Parking.assess(10.0, -5)) // unplausible Zeit
    }

    @Test fun noteAloneIsEnoughAndNeedsNoPosition() {
        val m = Parking.build("Ebene 3, Säule B", includePosition = false, position = null, accuracyMeters = null, fixAgeMs = null, nowMs = 100)
        assertNotNull(m)
        assertEquals("Ebene 3, Säule B", m.note)
        assertNull(m.position)
        assertNull(m.accuracyMeters)
    }

    @Test fun positionOnlyWithWishAndFreshFix() {
        assertNull(Parking.build(null, true, here, 10.0, 31_000, 1)) // Fix zu alt, keine Notiz: nichts zu merken
        assertNull(Parking.build(null, false, here, 10.0, 1_000, 1)) // Position nicht gewuenscht
        val m = Parking.build(null, true, here, 10.0, 1_000, 5)!!
        assertEquals(here, m.position)
        assertEquals(10.0, m.accuracyMeters)
        // alter Fix, aber Notiz: nur Notiz, ohne Position und ohne Genauigkeit
        val n = Parking.build("Parkhaus Nord", true, here, 10.0, 99_000, 5)!!
        assertNull(n.position); assertNull(n.accuracyMeters)
    }

    @Test fun emptyOrWhitespaceNoteIsNotAMark() {
        assertNull(Parking.build("   ", false, null, null, null, 1))
        assertNull(Parking.build("\u0000\n", false, null, null, null, 1))
    }

    @Test fun noteIsCleanedAndLimited() {
        assertEquals("a".repeat(Parking.MAX_NOTE), Parking.cleanNote("a".repeat(500)))
        assertEquals("Ebene 3", Parking.cleanNote("  Ebene\u0000 3\n "))
    }

    @Test fun onlyWhenStandingStill() {
        assertTrue(Parking.canSaveWhileMoving(null)) // keine Navigation, Geschwindigkeit unbekannt
        assertTrue(Parking.canSaveWhileMoving(0))
        assertTrue(Parking.canSaveWhileMoving(4))
        assertFalse(Parking.canSaveWhileMoving(5))
        assertFalse(Parking.canSaveWhileMoving(80))
    }

    @Test fun encodeDecodeRoundtripAndBrokenData() {
        val m = ParkingMark("Ebene 3", here, 12.5, 123456L)
        assertEquals(m, Parking.decode(Parking.encode(m)))
        val noteOnly = ParkingMark("Hinterhof", null, null, 7L)
        assertEquals(noteOnly, Parking.decode(Parking.encode(noteOnly)))
        assertNull(Parking.decode(null))
        assertNull(Parking.decode("kaputt"))
        assertNull(Parking.decode("""{"at":5}""")) // weder Notiz noch Position
        assertNull(Parking.decode("""{"lat":99.0,"lon":8.0,"at":5}""")) // ungueltige Koordinate
    }
}
