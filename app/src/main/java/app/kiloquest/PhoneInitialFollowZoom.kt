package app.kiloquest

import app.kiloquest.nav.LatLon

/** One close camera move per phone navigation session; ordinary marker updates keep their zoom. */
internal class PhoneInitialFollowZoom {
    private var handled = false

    /** Do not override a user gesture even if the first usable position has not arrived yet. */
    fun onGesture() {
        handled = true
    }

    fun target(styleReady: Boolean, point: LatLon?, fixElapsedNanos: Long?, nowElapsedNanos: Long): LatLon? {
        if (handled || !styleReady || !usable(point) || !fresh(fixElapsedNanos, nowElapsedNanos)) return null
        handled = true
        return point
    }

    companion object {
        const val ZOOM = 16.0
        // Same initial age bound as the existing GPS-quality diagnostics; no new accuracy or routing policy.
        private const val MAX_FIX_AGE_NANOS = 10_000_000_000L

        private fun fresh(fix: Long?, now: Long): Boolean =
            fix != null && fix > 0L && now >= fix && now - fix <= MAX_FIX_AGE_NANOS
        fun usable(point: LatLon?): Boolean =
            point != null && point.lat in -90.0..90.0 && point.lon in -180.0..180.0
    }
}
