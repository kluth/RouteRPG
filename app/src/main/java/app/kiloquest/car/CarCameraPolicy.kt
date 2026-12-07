package app.kiloquest.car

internal enum class CarCameraCommand { MANUAL, HOLD, FOLLOW, OVERVIEW, IDLE_POSITION }

internal class CarCameraPolicy {
    private var guiding = false
    private var manual = false

    /** Returns true when changing mode should clear camera caches. */
    fun observeGuidance(active: Boolean): Boolean {
        if (guiding == active) return false
        guiding = active
        manual = false
        return true
    }

    fun takeManualControl() { manual = true }
    fun recenter() { manual = false }

    fun command(hasUsableFix: Boolean, hasRoute: Boolean, hasIdlePosition: Boolean): CarCameraCommand = when {
        manual -> CarCameraCommand.MANUAL
        guiding -> if (hasUsableFix) CarCameraCommand.FOLLOW else CarCameraCommand.HOLD
        hasRoute -> CarCameraCommand.OVERVIEW
        hasIdlePosition -> CarCameraCommand.IDLE_POSITION
        else -> CarCameraCommand.HOLD
    }

    companion object {
        fun hasPanDelta(x: Float, y: Float): Boolean =
            x.isFinite() && y.isFinite() && (x != 0f || y != 0f)

        /** Null means the request would not actually change the current zoom. */
        fun manualZoomTarget(current: Double, delta: Double): Double? {
            if (!current.isFinite() || !delta.isFinite() || delta == 0.0) return null
            return (current + delta).coerceIn(2.0, 19.0).takeIf { it != current }
        }

        /** Base speed buckets retained from the existing Auto follow view; no broad fits. */
        fun followZoom(speedMps: Float?, nextTurnMeters: Double?): Double {
            val kmh = speedMps?.takeIf { it.isFinite() && it >= 0f }?.toDouble()?.times(3.6)
            val base = when {
                kmh == null -> 16.0
                kmh < 30 -> 17.0
                kmh < 60 -> 16.0
                kmh < 100 -> 15.0
                else -> 14.0
            }
            val threshold = ((kmh ?: 40.0) / 3.6 * 6.0).coerceIn(65.0, 170.0)
            val turnBoost = nextTurnMeters?.takeIf { it.isFinite() && it >= 0 }
                ?.let { (1.0 - it / threshold).coerceIn(0.0, 1.0) * 0.8 } ?: 0.0
            return (base + turnBoost).coerceIn(14.0, 17.5)
        }

        /** Surface-relative coordinates from the host, or conservative whole-surface fallback. */
        fun padding(width: Int, height: Int, left: Int, top: Int, right: Int, bottom: Int,
                    guiding: Boolean): CarCameraInsets {
            if (width <= 0 || height <= 0) return CarCameraInsets(0, 0, 0, 0)
            val valid = left >= 0 && top >= 0 && right <= width && bottom <= height &&
                right > left && bottom > top
            val l = if (valid) left else 0
            val t = if (valid) top else 0
            val r = if (valid) right else width
            val b = if (valid) bottom else height
            val ahead = if (guiding) ((b - t) * 0.30).toInt() else 0
            return CarCameraInsets(l, t + ahead, width - r, height - b)
        }
    }
}

internal data class CarCameraInsets(val left: Int, val top: Int, val right: Int, val bottom: Int)
