package app.kiloquest

import app.kiloquest.nav.LatLon

/** One qualified fix for the navigation camera; independent of the legacy marker position. */
data class CameraFix(
    val position: LatLon,
    val speedMps: Float?,
    val bearingDegrees: Float?,
    val measuredAtElapsedNanos: Long,
    val horizontalAccuracyMeters: Float,
) {
    fun isUsable(nowElapsedNanos: Long): Boolean =
        measuredAtElapsedNanos >= 0L && nowElapsedNanos >= measuredAtElapsedNanos &&
            nowElapsedNanos - measuredAtElapsedNanos <= MAX_AGE_NANOS &&
            horizontalAccuracyMeters.isFinite() && horizontalAccuracyMeters in 0f..MAX_ACCURACY_METERS &&
            position.lat.isFinite() && position.lat in -90.0..90.0 &&
            position.lon.isFinite() && position.lon in -180.0..180.0

    /** Do not let a delayed callback renew position, heading or speed. */
    fun newerThan(previous: CameraFix?, nowElapsedNanos: Long): Boolean =
        isUsable(nowElapsedNanos) && (previous == null || measuredAtElapsedNanos > previous.measuredAtElapsedNanos)

    companion object {
        const val MAX_AGE_NANOS = 10_000_000_000L
        const val MAX_ACCURACY_METERS = 50f
    }
}
