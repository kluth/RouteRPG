package app.kiloquest

import app.kiloquest.nav.LatLon
import org.junit.Assert.*
import org.junit.Test

class PhoneCameraPolicyTest {
    @Test fun delayedFirstFixReplacesWaitNotRoutePreview() {
        assertEquals(PhoneCameraMode.PREVIEW, mode(navigating = false))
        assertEquals(PhoneCameraMode.HOLD, mode(navigating = true))
        assertEquals(PhoneCameraMode.FOLLOW, mode(navigating = true, usableFix = true))
    }

    @Test fun firstFixBeforeStyleOrLayoutCannotMoveUntilBothAreReady() {
        assertEquals(PhoneCameraMode.HOLD, mode(navigating = true, usableFix = true, style = false))
        assertEquals(PhoneCameraMode.HOLD, mode(navigating = true, usableFix = true, layout = false))
        assertEquals(PhoneCameraMode.FOLLOW, mode(navigating = true, usableFix = true))
    }

    @Test fun gpsLossHoldsEvenWithALongRouteAndManualPanOverridesFreshFix() {
        assertEquals(PhoneCameraMode.HOLD, mode(navigating = true, usableFix = false))
        assertEquals(PhoneCameraMode.HOLD, mode(navigating = true, usableFix = true, following = false))
        assertEquals(PhoneCameraMode.FOLLOW, mode(navigating = true, usableFix = true, following = true))
        assertEquals(PhoneCameraMode.HOLD, mode(navigating = true, usableFix = false, following = true))
    }

    @Test fun approachZoomsInAndSpeedBroadensWithoutWorldZoomOrInvalidInputs() {
        val road = PhoneCameraPolicy.zoom(0f, 600.0)
        assertTrue(PhoneCameraPolicy.zoom(0f, 20.0) > road)
        assertTrue(PhoneCameraPolicy.zoom(30f, 600.0) < road)
        assertTrue(PhoneCameraPolicy.zoom(30f, 20.0) in 14.5..17.0)
        assertEquals(PhoneCameraPolicy.zoom(null, null), PhoneCameraPolicy.zoom(Float.NaN, Double.POSITIVE_INFINITY), 0.0)
    }

    @Test fun nearTurnLeadsTheCameraButCannotPullItAcrossTheRegion() {
        val here = LatLon(51.0, 7.0)
        val near = LatLon(51.002, 7.0)
        val far = LatLon(52.0, 8.0)
        val lead = PhoneCameraPolicy.center(here, near, 225.0)
        assertTrue(lead.lat > here.lat && lead.lat < near.lat)
        assertEquals(here, PhoneCameraPolicy.center(here, far, 225.0))
        assertEquals(here, PhoneCameraPolicy.center(here, near, 600.0))
        assertEquals(here, PhoneCameraPolicy.center(here, near, Double.NaN))
    }

    private fun mode(navigating: Boolean, usableFix: Boolean = false, following: Boolean = true,
        style: Boolean = true, layout: Boolean = true) =
        PhoneCameraPolicy.mode(navigating, following, style, layout, true, usableFix)
}
