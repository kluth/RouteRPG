package app.kiloquest

import app.kiloquest.nav.LatLon
import org.junit.Assert.*
import org.junit.Test

class PhoneInitialFollowZoomTest {
    private val first = LatLon(12.0, 31.0)
    private val next = LatLon(12.001, 31.001)

    @Test fun delayedFirstPositionZoomsOnceAndDoesNotZoomOnRecoveryOrStyleCallback() {
        val camera = PhoneInitialFollowZoom()
        assertNull(camera.target(true, null))
        assertEquals(first, camera.target(true, first))
        assertEquals(16.0, PhoneInitialFollowZoom.ZOOM, 0.0)
        assertNull(camera.target(true, null))
        assertNull(camera.target(true, next))
        assertNull(camera.target(false, next))
        assertNull(camera.target(true, next))
    }

    @Test fun styleCanBecomeReadyAfterPositionAndInvalidFixDoesNotConsumeZoom() {
        val camera = PhoneInitialFollowZoom()
        assertNull(camera.target(false, first))
        for (invalid in listOf(LatLon(Double.NaN, 0.0), LatLon(0.0, Double.POSITIVE_INFINITY), LatLon(91.0, 0.0))) {
            assertFalse(PhoneInitialFollowZoom.usable(invalid))
            assertNull(camera.target(true, invalid))
        }
        assertEquals(next, camera.target(true, next))
    }

    @Test fun manualGestureBeforeDelayedFixIsNotOverriddenButNewSessionCanZoom() {
        val camera = PhoneInitialFollowZoom()
        assertNull(camera.target(true, null))
        camera.onGesture()
        assertNull(camera.target(true, first))
        assertNull(camera.target(true, next))
        assertEquals(next, PhoneInitialFollowZoom().target(true, next))
    }
}
