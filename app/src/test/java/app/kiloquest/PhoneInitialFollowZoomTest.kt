package app.kiloquest

import app.kiloquest.nav.LatLon
import org.junit.Assert.*
import org.junit.Test

class PhoneInitialFollowZoomTest {
    private val first = LatLon(12.0, 31.0)
    private val next = LatLon(12.001, 31.001)
    private val now = 90_000_000_000L

    private fun PhoneInitialFollowZoom.atFreshFix(styleReady: Boolean, point: LatLon?) =
        target(styleReady, point, now, now)

    @Test fun delayedFirstPositionZoomsOnceAndDoesNotZoomOnRecoveryOrStyleCallback() {
        val camera = PhoneInitialFollowZoom()
        assertNull(camera.atFreshFix(true, null))
        assertEquals(first, camera.atFreshFix(true, first))
        assertEquals(16.0, PhoneInitialFollowZoom.ZOOM, 0.0)
        assertNull(camera.atFreshFix(true, null))
        assertNull(camera.atFreshFix(true, next))
        assertNull(camera.atFreshFix(false, next))
        assertNull(camera.atFreshFix(true, next))
    }

    @Test fun styleCanBecomeReadyAfterPositionAndInvalidFixDoesNotConsumeZoom() {
        val camera = PhoneInitialFollowZoom()
        assertNull(camera.atFreshFix(false, first))
        for (invalid in listOf(LatLon(Double.NaN, 0.0), LatLon(0.0, Double.POSITIVE_INFINITY), LatLon(91.0, 0.0))) {
            assertFalse(PhoneInitialFollowZoom.usable(invalid))
            assertNull(camera.atFreshFix(true, invalid))
        }
        assertEquals(next, camera.atFreshFix(true, next))
    }

    @Test fun manualGestureBeforeDelayedFixIsNotOverriddenButNewSessionCanZoom() {
        val camera = PhoneInitialFollowZoom()
        assertNull(camera.atFreshFix(true, null))
        camera.onGesture()
        assertNull(camera.atFreshFix(true, first))
        assertNull(camera.atFreshFix(true, next))
        assertEquals(next, PhoneInitialFollowZoom().atFreshFix(true, next))
    }

    @Test fun cachedFixDoesNotConsumeFirstZoomAndSameCoordinatesCanBecomeFresh() {
        val camera = PhoneInitialFollowZoom()
        assertNull(camera.target(true, first, now - 40_000_000_000L, now))
        assertEquals(first, camera.target(true, first, now - 1L, now))
        assertNull(camera.target(true, next, now, now))
    }

    @Test fun rejectsUnknownZeroNegativeAndFutureOrOverflowingTimesWithoutLatching() {
        val camera = PhoneInitialFollowZoom()
        for (invalid in listOf(null, 0L, -1L, Long.MIN_VALUE, now + 1L, Long.MAX_VALUE)) {
            assertNull(camera.target(true, first, invalid, now))
        }
        assertNull(camera.target(true, first, 1L, Long.MAX_VALUE))
        assertNull(camera.target(true, first, now, Long.MIN_VALUE))
        assertEquals(next, camera.target(true, next, now, now))
    }

    @Test fun assessesAgeWhenStyleBecomesReadyWithInclusiveTenSecondBoundary() {
        val camera = PhoneInitialFollowZoom()
        assertNull(camera.target(false, first, now, now))
        assertNull(camera.target(true, first, now, now + 10_000_000_001L))
        val current = now + 1_000_000_000L
        assertEquals(next, camera.target(true, next, current, current + 10_000_000_000L))
    }
}
