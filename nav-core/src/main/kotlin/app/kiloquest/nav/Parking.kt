package app.kiloquest.nav

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** Ein gemerkter Parkplatz (Issue #11): Notiz und/oder Position. Nur lokal, nie geteilt, nie in die Route uebernommen. */
data class ParkingMark(
    val note: String?,
    val position: LatLon?,
    /** Vom Geraet gemeldete ungefaehre Genauigkeit in Metern; null = nicht gemeldet. */
    val accuracyMeters: Double?,
    val savedAtMs: Long,
)

enum class ParkingAccuracy { GOOD, WEAK, NONE }

object Parking {
    /** Bis zu dieser gemeldeten Genauigkeit gilt die Position als brauchbar; darueber Hinweis. Keine Zusage. */
    const val GOOD_MAX_METERS = 50.0
    const val MAX_NOTE = 80
    /** Aelter darf der letzte Standortfix nicht sein, damit er als "jetzt" gilt. */
    const val FIX_MAX_AGE_MS = 30_000L
    /** Ab dieser Geschwindigkeit (km/h) wird nicht gemerkt: nur im Stand. */
    const val MOVING_KMH = 5

    /** Bewertet die Position: ohne Fix, mit altem Fix oder ohne gemeldete Genauigkeit NONE (nie "genau" vortaeuschen). */
    fun assess(accuracyMeters: Double?, fixAgeMs: Long?): ParkingAccuracy = when {
        accuracyMeters == null || fixAgeMs == null || fixAgeMs > FIX_MAX_AGE_MS || fixAgeMs < 0 -> ParkingAccuracy.NONE
        accuracyMeters <= GOOD_MAX_METERS -> ParkingAccuracy.GOOD
        else -> ParkingAccuracy.WEAK
    }

    fun cleanNote(raw: String?): String? = raw?.filter { !it.isISOControl() }?.trim()?.take(MAX_NOTE)?.takeIf { it.isNotEmpty() }

    /** Merken nur im Stand; bei unbekannter Geschwindigkeit (keine Navigation) erlaubt. */
    fun canSaveWhileMoving(speedKmh: Int?): Boolean = speedKmh == null || speedKmh < MOVING_KMH

    /**
     * Baut den Merker. Die Position wird nur uebernommen, wenn [includePosition] gewuenscht ist UND ein frischer Fix vorliegt
     * (sonst bleibt nur die Notiz). Null, wenn weder Notiz noch Position uebrig bleiben.
     */
    fun build(note: String?, includePosition: Boolean, position: LatLon?, accuracyMeters: Double?, fixAgeMs: Long?, nowMs: Long): ParkingMark? {
        val n = cleanNote(note)
        val fresh = position != null && fixAgeMs != null && fixAgeMs in 0..FIX_MAX_AGE_MS
        val pos = if (includePosition && fresh) position else null
        if (n == null && pos == null) return null
        return ParkingMark(n, pos, if (pos != null) accuracyMeters else null, nowMs)
    }

    fun encode(m: ParkingMark): String = buildJsonObject {
        m.note?.let { put("note", it) }
        m.position?.let { put("lat", it.lat); put("lon", it.lon) }
        m.accuracyMeters?.let { put("acc", it) }
        put("at", m.savedAtMs)
    }.toString()

    /** Liest den gespeicherten Merker; kaputte oder leere Daten ergeben null. */
    fun decode(text: String?): ParkingMark? = runCatching {
        val o = Json.parseToJsonElement(text ?: return null).jsonObject
        val note = cleanNote((o["note"] as? JsonPrimitive)?.content)
        val lat = o["lat"]?.jsonPrimitive?.doubleOrNull
        val lon = o["lon"]?.jsonPrimitive?.doubleOrNull
        val pos = if (lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0) LatLon(lat, lon) else null
        val at = o["at"]?.jsonPrimitive?.longOrNull ?: return null
        if (note == null && pos == null) return null
        ParkingMark(note, pos, if (pos != null) o["acc"]?.jsonPrimitive?.doubleOrNull else null, at)
    }.getOrNull()
}
