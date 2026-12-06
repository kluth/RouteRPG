package app.kiloquest.nav

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Woher die Angaben zu einem Rastplatz stammen. */
enum class StopSource { OSM, OPERATOR }

/**
 * Datenstand eines Rastplatz-Vorschlags (Issue #10). Drei getrennte Dinge, nie vermischen:
 * - [fetchedAtMs]: wann die App die Daten abgerufen hat (Epochenmillisekunden);
 * - [osmBaseMs]: Datenstand von OpenStreetMap laut Quelle, nur wenn geliefert (null = unbekannt);
 * - das Pruefdatum eines einzelnen Ortes (`check_date`) steht am [RestStop] selbst.
 * Ein OSM-Datenstand sagt nichts darueber, wann der konkrete Platz oder seine Oeffnungszeiten zuletzt geprueft wurden.
 */
data class StopDataStamp(val source: StopSource, val fetchedAtMs: Long, val osmBaseMs: Long? = null)

object StopData {
    /** Aelter als das gilt der Abruf als "gespeicherter Stand" (keine Live-Anzeige); nur eine erste Schwelle, kein Beleg fuer Oeffnungszeiten. */
    const val STORED_AFTER_MS = 24L * 3_600_000L

    /** Ein Abruf gilt als gespeichert, wenn er aus einem Offline-Paket stammt, aelter als [STORED_AFTER_MS] ist oder ein Zeitpunkt fehlt. */
    fun isStored(fetchedAtMs: Long, nowMs: Long, fromOfflinePack: Boolean = false): Boolean =
        fromOfflinePack || fetchedAtMs <= 0 || nowMs - fetchedAtMs > STORED_AFTER_MS

    /** `osm3s.timestamp_osm_base` aus einer Overpass-JSON-Antwort, falls vorhanden und lesbar; sonst null (unbekannt). */
    fun osmBaseMillis(body: String): Long? = runCatching {
        val ts = Json.parseToJsonElement(body).jsonObject["osm3s"]?.jsonObject?.get("timestamp_osm_base")?.jsonPrimitive?.content
        ts?.let { java.time.Instant.parse(it).toEpochMilli() }
    }.getOrNull()
}
