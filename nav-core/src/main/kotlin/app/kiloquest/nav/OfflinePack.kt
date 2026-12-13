package app.kiloquest.nav

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable data class PackManeuver(
    val type: Int, val text: String, val pre: String? = null, val post: String? = null,
    val streets: List<String> = emptyList(), val at: Double, val length: Double, val exit: Int? = null,
)
@Serializable data class PackSpeed(val from: Double, val to: Double, val limit: Int? = null)
@Serializable data class PackCountry(val at: Double, val code: String)
@Serializable data class PackToilet(
    val kind: String, val name: String? = null, val lat: Double, val lon: Double,
    val verified: Boolean = false, val features: List<String> = emptyList(), val hours: String? = null,
)
@Serializable data class PackLaneItem(val indications: List<String>, val valid: Boolean, val active: Boolean)
@Serializable data class PackLane(val at: Double, val lanes: List<PackLaneItem>)

/** Eine Quest, sprachneutral (Enum-Namen als Text). Die Umwandlung von/zu `Quest` liegt in der App. */
@Serializable data class PackQuest(
    val templateId: String, val textKey: String, val type: String, val trigger: Double, val kind: String,
    val options: List<String> = emptyList(), val correct: Int = -1, val points: Int = 10, val args: List<String> = emptyList(),
)

/**
 * Alles, was eine Route ohne Netz braucht: Linie und Anweisungen, Tempolimits, Laender, Toiletten/Rastplaetze am Weg,
 * Spurinfos und die bereits aufgeloesten Aufgaben. Kartenkacheln liegen im Offline-Speicher der Karte (siehe [mapMb]).
 */
@Serializable data class OfflinePack(
    val version: Int = 1,
    val id: String,
    val name: String,
    val destinationName: String,
    /** Lokaler Erstellungs-Tag (Epochentag); 0 falls ein älteres Paket kein Datum belegt. */
    val createdDay: Int = 0,
    val shape: String,
    val lengthMeters: Double,
    val durationSeconds: Double,
    val maneuvers: List<PackManeuver> = emptyList(),
    val speed: List<PackSpeed> = emptyList(),
    val speedCoveredUntil: Double = -1.0,
    val countries: List<PackCountry> = emptyList(),
    val toilets: List<PackToilet> = emptyList(),
    val lanes: List<PackLane> = emptyList(),
    val quests: List<PackQuest> = emptyList(),
    val mapMb: Int = 0,
)

/** Kleine Kopfdaten fuer die Liste, ohne die ganze Route zu laden. */
@Serializable data class OfflinePackMeta(val id: String, val name: String, val destinationName: String, val createdDay: Int = 0, val lengthMeters: Double, val mapMb: Int, val quests: Int, val toilets: Int)

object OfflinePackCodec {
    const val VERSION = 1
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(p: OfflinePack): String = json.encodeToString(p)
    fun encodeMeta(m: OfflinePackMeta): String = json.encodeToString(m)

    /** null bei kaputten oder neueren Daten, nie ein Absturz. */
    fun decode(text: String?): OfflinePack? =
        runCatching { json.decodeFromString<OfflinePack>(text ?: return null) }.getOrNull()?.takeIf { it.version <= VERSION }

    fun decodeMeta(text: String?): OfflinePackMeta? = runCatching { json.decodeFromString<OfflinePackMeta>(text ?: return null) }.getOrNull()

    fun meta(p: OfflinePack) = OfflinePackMeta(p.id, p.name, p.destinationName, p.createdDay, p.lengthMeters, p.mapMb, p.quests.size, p.toilets.size)

    fun build(
        id: String, name: String, destinationName: String, createdDay: Int, route: Route,
        speed: SpeedProfile, countries: List<Pair<Double, String>>, toilets: List<ToiletStop>, lanes: List<LaneGuidance>,
        quests: List<PackQuest>, mapMb: Int,
    ) = OfflinePack(
        VERSION, id, name, destinationName, createdDay, PolylineCodec.encode(route.line.points), route.lengthMeters, route.durationSeconds,
        route.maneuvers.map { PackManeuver(it.type, it.instruction, it.verbalPre, it.verbalPost, it.streetNames, it.atMeters, it.lengthMeters, it.roundaboutExit) },
        speed.snapshot().map { PackSpeed(it.fromMeters, it.toMeters, it.limitKmh) }, speed.coveredUntilMeters,
        countries.map { PackCountry(it.first, it.second) },
        toilets.map { PackToilet(it.kind.name, it.name, it.position.lat, it.position.lon, it.verified, it.features.map { f -> f.name }, it.openingHours) },
        lanes.map { l -> PackLane(l.atMeters, l.lanes.map { PackLaneItem(it.indications, it.valid, it.active) }) },
        quests, mapMb,
    )

    fun route(p: OfflinePack): Route {
        val points = decodePackShape(p.shape)
        val line = Polyline(points)
        require(line.lengthMeters.isFinite() && line.lengthMeters > 0.0 &&
            points.zipWithNext().any { (a, b) ->
                a.lat != b.lat || (kotlin.math.abs(a.lat) != 90.0 && a.lon != b.lon &&
                    kotlin.math.abs(a.lon - b.lon) != 360.0)
            }) { "Offline route needs nonzero geometry" }
        return Route(
            line,
            p.maneuvers.map { Maneuver(it.type, it.text, it.pre, it.post, it.streets, it.at, it.length, it.exit) },
            p.lengthMeters, p.durationSeconds,
        )
    }

    // Only Offline Pack v1 is tightened here. Other polyline callers keep their existing input rules.
    private fun decodePackShape(encoded: String): List<LatLon> {
        var index = 0
        fun delta(): Long {
            var value = 0L
            // Two valid world coordinates can differ by at most 360 degrees at precision six.
            for (shift in 0..25 step 5) {
                require(index < encoded.length) { "Incomplete offline route coordinate" }
                val part = encoded[index++].code - 63
                require(part in 0..63) { "Invalid offline route character" }
                value = value or ((part and 31).toLong() shl shift)
                if (part < 32) return if (value and 1L == 0L) value shr 1 else (value shr 1).inv()
            }
            throw IllegalArgumentException("Offline route coordinate is too large")
        }
        val points = ArrayList<LatLon>()
        var lat = 0L
        var lon = 0L
        while (index < encoded.length) {
            lat += delta()
            lon += delta()
            require(lat in -90_000_000L..90_000_000L && lon in -180_000_000L..180_000_000L) {
                "Offline route coordinate out of bounds"
            }
            points += LatLon(lat / 1_000_000.0, lon / 1_000_000.0)
        }
        return points
    }

    fun speedProfile(p: OfflinePack) = SpeedProfile.restore(p.speed.map { SpeedSegment(it.from, it.to, it.limit) }, p.speedCoveredUntil)

    fun countryTimeline(p: OfflinePack): CountryTimeline? = p.countries.takeIf { it.isNotEmpty() }?.let { c -> CountryTimeline(c.map { it.at to it.code }) }

    fun toilets(p: OfflinePack): List<ToiletStop> = p.toilets.mapNotNull { t ->
        val kind = runCatching { ToiletKind.valueOf(t.kind) }.getOrNull() ?: return@mapNotNull null
        ToiletStop(kind, t.name, LatLon(t.lat, t.lon), t.verified, t.features.mapNotNull { f -> runCatching { StopFeature.valueOf(f) }.getOrNull() }.toSet(), t.hours)
    }

    fun lanes(p: OfflinePack): List<LaneGuidance> = p.lanes.map { l -> LaneGuidance(l.at, l.lanes.map { Lane(it.indications, it.valid, it.active) }) }
}
