package app.kiloquest.nav

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** #265 isolated test contract. No production thresholds, routing requests or UI. */
class PreviewOriginPolicyTest {
    private sealed interface Origin {
        data class FromDevice(val measuredAtNanos: Long?, val horizontalAccuracyM: Float?) : Origin
        data class SelectedForPlanning(val hasCoordinates: Boolean) : Origin
    }

    private data class Limits(val maxAgeNanos: Long, val maxAccuracyM: Float)
    private enum class Qualification { CURRENT_FIX, PLANNING_ONLY, INSUFFICIENT }

    private fun qualify(origin: Origin, nowNanos: Long, limits: Limits): Qualification = when (origin) {
        is Origin.SelectedForPlanning ->
            if (origin.hasCoordinates) Qualification.PLANNING_ONLY else Qualification.INSUFFICIENT
        is Origin.FromDevice -> {
            val measured = origin.measuredAtNanos
            val radius = origin.horizontalAccuracyM
            if (measured == null || measured < 0 || measured > nowNanos ||
                nowNanos - measured > limits.maxAgeNanos ||
                radius == null || !radius.isFinite() || radius < 0 || radius > limits.maxAccuracyM
            ) Qualification.INSUFFICIENT else Qualification.CURRENT_FIX
        }
    }

    private data class PreviewKey(val session: Long, val request: Long, val destination: String)
    // Applies both to a late success and to a late error. This deliberately does not qualify guidance.
    private fun ownsResponse(returning: PreviewKey, current: PreviewKey?): Boolean = returning == current

    private val now = 15_000_000_000L
    private val limits = Limits(5_000_000_000L, 30f) // fixture values, not shipping thresholds

    @Test fun ageComesFromMeasurementAndExactFixtureBoundaryIsInclusive() {
        val boundary = now - limits.maxAgeNanos
        fun result(stamp: Long?) = qualify(Origin.FromDevice(stamp, 8f), now, limits)
        assertEquals(Qualification.CURRENT_FIX, result(boundary + 1))
        assertEquals(Qualification.CURRENT_FIX, result(boundary))
        assertEquals(Qualification.INSUFFICIENT, result(boundary - 1))
        assertEquals(Qualification.INSUFFICIENT, result(now + 1))
        assertEquals(Qualification.INSUFFICIENT, result(null))
        assertEquals(Qualification.INSUFFICIENT, result(Long.MIN_VALUE))
        assertEquals(Qualification.INSUFFICIENT, result(0))
    }

    @Test fun qualityMustAlsoBeKnownAndWithinItsTestThreshold() {
        fun result(radius: Float?) = qualify(Origin.FromDevice(now, radius), now, limits)
        assertEquals(Qualification.CURRENT_FIX, result(29.99f))
        assertEquals(Qualification.CURRENT_FIX, result(30f))
        for (invalid in listOf(null, 30.01f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertEquals(Qualification.INSUFFICIENT, result(invalid))
        }
    }

    @Test fun selectedPlanningPointNeverPretendsToBeALiveFix() {
        assertEquals(Qualification.PLANNING_ONLY,
            qualify(Origin.SelectedForPlanning(true), now, limits))
        assertEquals(Qualification.INSUFFICIENT,
            qualify(Origin.SelectedForPlanning(false), now, limits))
    }

    @Test fun lateSuccessOrErrorCannotReplaceNewDestinationOrSession() {
        val a = PreviewKey(1, 1, "A")
        val b = PreviewKey(1, 2, "B")
        assertFalse(ownsResponse(a, b))
        assertTrue(ownsResponse(b, b))
        assertFalse(ownsResponse(b, b.copy(request = 3))) // retry, same destination
        assertFalse(ownsResponse(b, null)) // canceled or access revoked
        assertFalse(ownsResponse(b, b.copy(session = 2))) // new projected session
    }
}
