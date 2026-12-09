package app.kiloquest

import app.kiloquest.nav.LatLon

/** One close camera move per phone navigation session; ordinary marker updates keep their zoom. */
internal class PhoneInitialFollowZoom {
    private var handled = false

    /** Do not override a user gesture even if the first usable position has not arrived yet. */
    fun onGesture() {
        handled = true
    }

    fun target(styleReady: Boolean, point: LatLon?): LatLon? {
        if (handled || !styleReady || !usable(point)) return null
        handled = true
        return point
    }

    companion object {
        const val ZOOM = 16.0
        fun usable(point: LatLon?): Boolean =
            point != null && point.lat in -90.0..90.0 && point.lon in -180.0..180.0
    }
}
