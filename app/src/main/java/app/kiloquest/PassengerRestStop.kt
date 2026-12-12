package app.kiloquest

import app.kiloquest.nav.LatLon
import app.kiloquest.nav.Polyline
import app.kiloquest.nav.RestStop
import app.kiloquest.nav.RestStops
import app.kiloquest.nav.Route
import app.kiloquest.nav.RouteAvoid
import app.kiloquest.nav.StopKind
import app.kiloquest.nav.ValhallaApi
import app.kiloquest.nav.haversine
import java.time.Instant
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

internal sealed interface PassengerStopResult {
    data class Found(val stop: RestStop, val osmBase: Instant?, val fetchedAt: Instant, val extraMeters: Double?) : PassengerStopResult
    data object None : PassengerStopResult
    data object Unavailable : PassengerStopResult
}

internal suspend fun findPassengerStop(
    route: Route,
    along: Double,
    language: String,
    avoid: Set<RouteAvoid>,
    stillEligible: () -> Boolean,
    overpass: suspend (String) -> String,
    routing: (suspend (String) -> String)?,
): PassengerStopResult {
    if (!stillEligible() || !along.isFinite() || along < 0) return PassengerStopResult.Unavailable
    val from = along + 1_000.0
    val to = minOf(route.line.lengthMeters - 500.0, along + 35_000.0)
    if (to <= from) return PassengerStopResult.None
    val data = try {
        val raw = overpass(passengerStopQuery(route.line, from, to))
        val fetchedAt = Instant.now()
        val response = JSONObject(raw)
        // Overpass can return a partial result and a remark together; don't present it as complete.
        require(!response.has("remark") && response.optJSONArray("elements") != null)
        val stamp = response.optJSONObject("osm3s")?.optString("timestamp_osm_base", "")?.takeIf { it.isNotBlank() }
            ?.let { runCatching { Instant.parse(it) }.getOrNull() }
            ?.takeIf { it <= fetchedAt }
        val stops = RestStops.parse(raw, route, from, to, nearbyMeters = 100.0)
            .filter { (it.kind == StopKind.REST_AREA || it.kind == StopKind.SERVICES) &&
                it.alongMeters.isFinite() && it.position.lat in -90.0..90.0 && it.position.lon in -180.0..180.0 }
        Triple(stops, stamp, fetchedAt)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        return PassengerStopResult.Unavailable
    }
    if (!stillEligible()) return PassengerStopResult.Unavailable
    val best = data.first.minWithOrNull(compareBy<RestStop> { !it.toiletsNearby }.thenBy { it.alongMeters }) ?: return PassengerStopResult.None
    val extra = if (routing == null) null else try {
        val approach = route.line.pointForEstimate(maxOf(along, best.alongMeters - 1_000.0))
        val rejoin = route.line.pointForEstimate(minOf(route.line.lengthMeters, best.alongMeters + 2_500.0))
        if (approach == null || rejoin == null || haversine(approach, rejoin) < 400.0) null
        else {
            val direct = ValhallaApi.parseRoute(routing(ValhallaApi.buildRouteRequest(approach, rejoin, language, avoid = avoid)))
            if (!stillEligible()) return PassengerStopResult.Unavailable
            val via = ValhallaApi.parseLegRoutes(routing(ValhallaApi.buildRequest(listOf(approach, best.position, rejoin), language, avoid = avoid)))
            val endPointsFit = via.size == 2 && direct.between(approach, rejoin, 80.0, 80.0) &&
                via[0].between(approach, best.position, 80.0, 120.0) &&
                via[1].between(best.position, rejoin, 120.0, 80.0)
            (via.sumOf { it.lengthMeters } - direct.lengthMeters).takeIf { endPointsFit && it.isFinite() && it >= 0.0 }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
    return if (stillEligible()) PassengerStopResult.Found(best, data.second, data.third, extra) else PassengerStopResult.Unavailable
}

private fun passengerStopQuery(line: Polyline, from: Double, to: Double): String {
    val samples = generateSequence(from) { (it + 1_000.0).takeIf { next -> next < to } }.toList() + to
    val positionList = samples.mapNotNull(line::pointForEstimate).distinct().joinToString(",") {
        "%.5f,%.5f".format(java.util.Locale.ROOT, it.lat, it.lon)
    }
    require(positionList.isNotBlank())
    return "[out:json][timeout:20];(nwr(around:500,$positionList)[highway=rest_area];" +
        "nwr(around:500,$positionList)[highway=services];nwr(around:400,$positionList)[amenity=toilets];);out center tags 80;"
}

private fun Route.between(from: LatLon, to: LatLon, fromTolerance: Double, toTolerance: Double): Boolean =
    lengthMeters.isFinite() && lengthMeters > 0.0 &&
        haversine(from, line.points.first()) <= fromTolerance && haversine(to, line.points.last()) <= toTolerance

private fun Polyline.pointForEstimate(meters: Double): LatLon? {
    val index = indexAtMeters(meters.coerceIn(0.0, lengthMeters))
    val a = points[index]
    val b = points.getOrNull(index + 1) ?: return a
    val distance = cumulative[index + 1] - cumulative[index]
    if (distance <= 0.0 || kotlin.math.abs(a.lon - b.lon) >= 180.0) return null
    val t = ((meters - cumulative[index]) / distance).coerceIn(0.0, 1.0)
    return LatLon(a.lat + t * (b.lat - a.lat), a.lon + t * (b.lon - a.lon))
}
