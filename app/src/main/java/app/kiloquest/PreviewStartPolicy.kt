package app.kiloquest

import app.kiloquest.nav.LatLon
import app.kiloquest.nav.haversine

internal object PreviewStartPolicy {
    // QA candidate: guard only gross start displacement, not road/lane matching.
    // Requires calibration with synthetic routes and seated device acceptance before release.
    const val MAX_START_DRIFT_METERS = 100.0

    fun allows(origin: LatLon, latest: CameraFix?, nowNanos: Long): Boolean =
        latest != null && latest.isUsable(nowNanos) &&
            haversine(origin, latest.position) <= MAX_START_DRIFT_METERS
}
