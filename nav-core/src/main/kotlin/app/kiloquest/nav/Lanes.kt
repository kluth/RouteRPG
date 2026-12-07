package app.kiloquest.nav

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

enum class LaneHint { LEFT, MIDDLE, RIGHT, ANY }

/** Eine Fahrspur vor einer Kreuzung. [valid] = fuehrt zum Manoever, [active] = empfohlene Spur. */
data class Lane(val indications: List<String>, val valid: Boolean, val active: Boolean) {
    /** Pfeilsymbol fuer die Anzeige (bevorzugt die gueltige Richtung). */
    val symbol: String get() = laneSymbol(indications.firstOrNull() ?: "none")
}

fun laneSymbol(indication: String): String = when (indication) {
    "left" -> "←"
    "slight left" -> "↖"
    "sharp left" -> "↙"
    "straight" -> "↑"
    "right" -> "→"
    "slight right" -> "↗"
    "sharp right" -> "↘"
    "uturn" -> "↶"
    else -> "·"
}

/** Spurinformation an einem Manoever (Streckenmeter ab Routenstart). */
data class LaneGuidance(val atMeters: Double, val lanes: List<Lane>) {
    /** Wo liegen die gueltigen Spuren? ANY, wenn alle oder keine gueltig sind oder nur eine Spur existiert. */
    fun hint(): LaneHint {
        val n = lanes.size
        val valid = lanes.indices.filter { lanes[it].valid }
        if (n < 2 || valid.isEmpty() || valid.size == n) return LaneHint.ANY
        val mean = valid.average()
        val center = (n - 1) / 2.0
        return when {
            mean < center - 0.25 -> LaneHint.LEFT
            mean > center + 0.25 -> LaneHint.RIGHT
            else -> LaneHint.MIDDLE
        }
    }
}

/** Liest Spuren aus Valhallas OSRM-Antwort (`format: osrm`) und ordnet sie der nativen Route zu. */
object LaneParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun parseOsrm(body: String, route: Route, maxOffsetMeters: Double = 40.0): List<LaneGuidance> {
        val legs = (json.parseToJsonElement(body).jsonObject["routes"] as? JsonArray)
            ?.firstOrNull()?.jsonObject?.get("legs") as? JsonArray ?: return emptyList()
        val result = ArrayList<LaneGuidance>()
        var from = 0
        for (leg in legs) {
            for (step in (leg.jsonObject["steps"] as? JsonArray).orEmpty()) {
                val st = step.jsonObject
                val man = st["maneuver"]?.jsonObject ?: continue
                val type = man["type"]?.jsonPrimitive?.contentOrNull
                if (type == "depart" || type == "arrive") continue
                // Spuren am Manoeverpunkt = erste Kreuzung des Schritts
                val lanesJson = ((st["intersections"] as? JsonArray)?.firstOrNull()?.jsonObject?.get("lanes") as? JsonArray)
                    ?: continue
                val loc = man["location"] as? JsonArray ?: continue
                val lon = loc.getOrNull(0)?.jsonPrimitive?.doubleOrNull ?: continue
                val lat = loc.getOrNull(1)?.jsonPrimitive?.doubleOrNull ?: continue
                val lanes = lanesJson.map { l -> toLane(l.jsonObject) }
                if (lanes.size < 2) continue
                val proj = route.line.project(LatLon(lat, lon), fromSegment = from, window = 2_000)
                    .let { if (it.offsetMeters > maxOffsetMeters) route.line.project(LatLon(lat, lon)) else it }
                if (proj.offsetMeters > maxOffsetMeters) continue
                from = proj.segmentIndex
                result += LaneGuidance(proj.alongMeters, lanes)
            }
        }
        return result.sortedBy { it.atMeters }
    }

    private fun toLane(o: JsonObject): Lane {
        val ind = (o["indications"] as? JsonArray).orEmpty().map { it.jsonPrimitive.content }
        val valid = o["valid"]?.jsonPrimitive?.booleanOrNull ?: false
        val active = o["active"]?.jsonPrimitive?.booleanOrNull ?: false
        // Gueltige Richtung zuerst anzeigen
        val vi = o["valid_indication"]?.jsonPrimitive?.contentOrNull
        val ordered = if (vi != null && vi in ind) listOf(vi) + ind.filter { it != vi } else ind
        return Lane(ordered, valid, active)
    }
}

/**
 * Binds a lane row to the native maneuver only when both sides have one plausible match.
 * The tolerance is along the route, not a GPS accuracy radius. Nearby non-target maneuvers
 * (including unknown types) count toward ambiguity instead of being silently ignored.
 */
private fun bindLanes(route: Route, laneRows: List<LaneGuidance>): Map<Int, LaneGuidance> {
    val maneuverMeters = route.maneuvers.map { it.atMeters }
    val total = route.lengthMeters
    if (!total.isFinite() || total <= 0.0 ||
        maneuverMeters.any { !it.isFinite() || it !in 0.0..total } ||
        maneuverMeters.zipWithNext().any { (a, b) -> a > b }
    ) return emptyMap()

    val matches = mutableMapOf<Int, LaneGuidance>()
    val ambiguous = hashSetOf<Int>()
    for (row in laneRows) {
        if (!row.atMeters.isFinite() || row.atMeters !in 0.0..total) continue
        val from = row.atMeters - MAX_LANE_MANEUVER_OFFSET_METERS
        val to = row.atMeters + MAX_LANE_MANEUVER_OFFSET_METERS
        var low = 0
        var high = maneuverMeters.size
        while (low < high) {
            val mid = low + (high - low) / 2
            if (maneuverMeters[mid] < from) low = mid + 1 else high = mid
        }
        var end = low
        while (end < maneuverMeters.size && maneuverMeters[end] <= to) end++
        when (end - low) {
            0 -> Unit
            1 -> if (matches.put(low, row) != null) ambiguous += low
            else -> for (i in low until end) ambiguous += i
        }
    }
    return matches.filter { (index, row) ->
        val kind = route.maneuvers[index].kind
        index !in ambiguous && kind !in NON_GUIDING_MANEUVER_KINDS && row.isUsableFor(kind)
    }
}

private const val MAX_LANE_MANEUVER_OFFSET_METERS = 12.0
private val NON_GUIDING_MANEUVER_KINDS = setOf(
    ManeuverKind.DEPART, ManeuverKind.DESTINATION, ManeuverKind.DESTINATION_LEFT,
    ManeuverKind.DESTINATION_RIGHT, ManeuverKind.UNKNOWN,
)

private val LEFT_TURN_INDICATIONS = setOf("slight left", "left", "sharp left")
private val RIGHT_TURN_INDICATIONS = setOf("slight right", "right", "sharp right")

private fun LaneGuidance.isUsableFor(kind: ManeuverKind): Boolean {
    if (lanes.size !in 2..8) return false
    val usable = lanes.indices.filter { lanes[it].valid }
    // A non-contiguous mask has no reliable single spoken side; invalid data uses normal guidance.
    if (usable.isEmpty() || usable.size == lanes.size || usable.last() - usable.first() + 1 != usable.size) return false
    // The renderer highlights the first indication; the parser puts OSRM's valid_indication first.
    // These are turn directions, not the physical lane-position hint (LaneHint.LEFT/RIGHT).
    val requiredTurn = when (kind) {
        ManeuverKind.LEFT -> LEFT_TURN_INDICATIONS
        ManeuverKind.RIGHT -> RIGHT_TURN_INDICATIONS
        else -> null
    }
    return usable.all { i ->
        val first = lanes[i].indications.firstOrNull().orEmpty()
        if (requiredTurn != null) first in requiredTurn else laneSymbol(first) != "·"
    }
}

/** The visual and spoken channels use the same binding, keyed by native maneuver index. */
class LaneAnnouncer(
    private val route: Route,
    lanes: List<LaneGuidance>,
    private val distanceMeters: Double = 700.0,
) {
    private val byManeuver = bindLanes(route, lanes)
    private val spoken = hashSetOf<Int>()

    fun next(guidance: GuidanceState): LaneGuidance? {
        val lane = current(guidance, distanceMeters) ?: return null
        return lane.takeIf { it.hint() != LaneHint.ANY && spoken.add(guidance.nextManeuverIndex) }
    }

    fun current(guidance: GuidanceState, showMeters: Double = 900.0): LaneGuidance? {
        if (guidance.isOffRoute || guidance.arrived || !guidance.alongMeters.isFinite() ||
            guidance.alongMeters !in 0.0..route.lengthMeters
        ) return null
        val index = guidance.nextManeuverIndex
        val lane = byManeuver[index] ?: return null
        return lane.takeIf { route.maneuvers[index].atMeters - guidance.alongMeters in 0.0..showMeters }
    }
}
