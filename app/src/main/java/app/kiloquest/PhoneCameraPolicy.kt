package app.kiloquest

import app.kiloquest.nav.LatLon
import app.kiloquest.nav.haversine
import kotlin.math.abs
import kotlin.math.round

internal enum class PhoneCameraMode { HOLD, PREVIEW, FOLLOW }

/** Route fit and active tracking are separate; an unavailable fix never fits the whole trip. */
internal object PhoneCameraPolicy {
    fun mode(navigating: Boolean, following: Boolean, styleReady: Boolean, viewportReady: Boolean,
        hasRoute: Boolean, hasUsableFix: Boolean): PhoneCameraMode = when {
        !styleReady || !viewportReady || !following -> PhoneCameraMode.HOLD
        navigating && hasUsableFix -> PhoneCameraMode.FOLLOW
        !navigating && hasRoute -> PhoneCameraMode.PREVIEW
        else -> PhoneCameraMode.HOLD
    }

    /** Aim between the accepted fix and a nearby on-route maneuver, never at a distant point. */
    fun center(position: LatLon, nextTurn: LatLon?, metersToTurn: Double?): LatLon {
        if (nextTurn == null || metersToTurn == null || metersToTurn !in 0.0..350.0 ||
            !nextTurn.lat.isFinite() || !nextTurn.lon.isFinite() || abs(nextTurn.lon - position.lon) > 180.0 ||
            haversine(position, nextTurn) > 350.0
        ) return position
        return LatLon(
            position.lat + (nextTurn.lat - position.lat) * 0.35,
            position.lon + (nextTurn.lon - position.lon) * 0.35,
        )
    }

    /** Speed broadens the view continuously; only a nearby turn requests more detail. */
    fun zoom(speedMps: Float?, metersToTurn: Double?): Double {
        val speed = speedMps?.takeIf { it.isFinite() && it >= 0f }?.toDouble() ?: 0.0
        val approaching = metersToTurn?.takeIf { it.isFinite() && it >= 0.0 }
            ?.let { (1.0 - it / 350.0).coerceIn(0.0, 1.0) } ?: 0.0
        val zoom = 16.5 - (speed / 35.0).coerceAtMost(1.0) * 1.75 + 0.5 * approaching
        return round(zoom * 4.0) / 4.0
    }
}
