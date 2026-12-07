package app.kiloquest.car

import org.junit.Assert.*
import org.junit.Test

class CarCameraPolicyTest {
    private fun CarCameraPolicy.withRoute(fix: Boolean) = command(fix, hasRoute = true, hasIdlePosition = true)

    @Test fun overviewThenWaitThenFollowEvenWithDelayedFix() {
        val camera = CarCameraPolicy()
        assertEquals(CarCameraCommand.OVERVIEW, camera.withRoute(false))
        assertTrue(camera.observeGuidance(true))
        assertEquals(CarCameraCommand.HOLD, camera.withRoute(false))
        assertEquals(CarCameraCommand.FOLLOW, camera.withRoute(true))
        assertEquals(CarCameraCommand.HOLD, camera.withRoute(false))
        assertTrue(camera.observeGuidance(false))
        assertEquals(CarCameraCommand.OVERVIEW, camera.withRoute(false))
    }

    @Test fun manualControlOutranksPositionAndRouteUntilExplicitRecenter() {
        val camera = CarCameraPolicy()
        camera.observeGuidance(true)
        camera.takeManualControl()
        assertFalse(camera.observeGuidance(true))
        assertEquals(CarCameraCommand.MANUAL, camera.withRoute(true))
        assertEquals(CarCameraCommand.MANUAL, camera.command(false, false, false))
        camera.recenter()
        assertEquals(CarCameraCommand.HOLD, camera.withRoute(false))
        assertEquals(CarCameraCommand.FOLLOW, camera.withRoute(true))
    }

    @Test fun newGuidanceStartsInFollowEvenAfterManualPreviewAndIdleShowsPosition() {
        val camera = CarCameraPolicy()
        assertEquals(CarCameraCommand.IDLE_POSITION, camera.command(true, false, true))
        camera.takeManualControl()
        assertEquals(CarCameraCommand.MANUAL, camera.withRoute(true))
        camera.observeGuidance(true)
        assertEquals(CarCameraCommand.FOLLOW, camera.withRoute(true))
    }

    @Test fun nearTurnBoostIsBoundedAndFasterRoadsStayFurtherOut() {
        val zoom = CarCameraPolicy.Companion::followZoom
        assertEquals(17.5, zoom(0f, 0.0), 0.0)
        assertEquals(17.0, zoom(0f, 2_000.0), 0.0)
        assertEquals(14.0, zoom(31f, Double.POSITIVE_INFINITY), 0.0)
        assertTrue(zoom(31f, 25.0) in 14.0..15.0)
        assertTrue(zoom(13f, 25.0) > zoom(13f, 5_000.0))
        assertEquals(16.0, zoom(Float.NaN, -10.0), 0.0)
    }

    @Test fun respectsHostOverlayAndAddsAheadSpaceOnlyInGuidance() {
        val padding = CarCameraPolicy.Companion::padding
        assertEquals(CarCameraInsets(200, 80, 90, 50), padding(1200, 600, 200, 80, 1110, 550, false))
        assertEquals(CarCameraInsets(200, 221, 90, 50), padding(1200, 600, 200, 80, 1110, 550, true))
        assertEquals(CarCameraInsets(0, 180, 0, 0), padding(1200, 600, 0, 0, 2000, 1, true))
        assertEquals(CarCameraInsets(0, 0, 0, 0), padding(0, 0, 0, 0, 0, 0, true))
    }

    @Test fun noOpHostEventsLeaveFollowOwnershipIntact() {
        val camera = CarCameraPolicy()
        camera.observeGuidance(true)
        assertFalse(CarCameraPolicy.hasPanDelta(0f, -0f))
        assertFalse(CarCameraPolicy.hasPanDelta(Float.NaN, 1f))
        assertNull(CarCameraPolicy.manualZoomTarget(16.0, 0.0))
        assertNull(CarCameraPolicy.manualZoomTarget(19.0, 1.0))
        assertNull(CarCameraPolicy.manualZoomTarget(2.0, -1.0))
        assertNull(CarCameraPolicy.manualZoomTarget(Double.NaN, 1.0))
        assertNull(CarCameraPolicy.manualZoomTarget(16.0, Double.POSITIVE_INFINITY))
        assertEquals(CarCameraCommand.FOLLOW, camera.withRoute(true))
    }

    @Test fun realPanOrZoomCanStillTakeManualOwnership() {
        val camera = CarCameraPolicy()
        camera.observeGuidance(true)
        assertTrue(CarCameraPolicy.hasPanDelta(0f, -8f))
        assertEquals(17.0, CarCameraPolicy.manualZoomTarget(16.0, 1.0)!!, 1e-9)
        assertEquals(19.0, CarCameraPolicy.manualZoomTarget(18.5, 1.0)!!, 1e-9)
        camera.takeManualControl()
        assertEquals(CarCameraCommand.MANUAL, camera.withRoute(true))
        camera.recenter()
        assertEquals(CarCameraCommand.FOLLOW, camera.withRoute(true))
    }
}
