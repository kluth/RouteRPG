package app.kiloquest

import app.kiloquest.nav.LatLon
import org.junit.Assert.*
import org.junit.Test

class CameraFixTest {
    private val now = 120_000_000_000L
    private fun fix(at: Long = now, accuracy: Float = 12f, point: LatLon = LatLon(12.0, 31.0)) =
        CameraFix(point, null, null, at, accuracy)

    @Test fun ageUsesMeasurementNotArrival() {
        assertTrue(fix(now - CameraFix.MAX_AGE_NANOS).isUsable(now))
        assertFalse(fix(now - CameraFix.MAX_AGE_NANOS - 1).isUsable(now))
        assertFalse(fix(now + 1).isUsable(now))
        assertFalse(fix(Long.MIN_VALUE).isUsable(now))
    }

    @Test fun missingOrUnusableAccuracyAndCoordinatesDoNotQualify() {
        for (accuracy in listOf(Float.NaN, Float.POSITIVE_INFINITY, -1f, 50.01f)) {
            assertFalse(fix(accuracy = accuracy).isUsable(now))
        }
        assertFalse(fix(point = LatLon(Double.NaN, 31.0)).isUsable(now))
        assertFalse(fix(point = LatLon(12.0, 181.0)).isUsable(now))
        assertTrue(fix(accuracy = 50f).isUsable(now))
    }

    @Test fun delayedFixDoesNotRenewLatestSnapshot() {
        assertFalse(fix(now - 2).newerThan(fix(now - 1), now))
        assertFalse(fix(now - 1).newerThan(fix(now - 1), now))
        assertTrue(fix(now).newerThan(fix(now - 1), now))
    }
}
