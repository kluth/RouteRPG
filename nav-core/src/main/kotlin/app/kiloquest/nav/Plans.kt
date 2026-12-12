package app.kiloquest.nav

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable data class PlanPlace(val name: String, val lat: Double, val lon: Double) {
    val position: LatLon get() = LatLon(lat, lon)
}

/** Feste Buchung: [checkInDay] als Epochentag (java.time.LocalDate.toEpochDay), [nights] Naechte. */
@Serializable data class PlanStay(val name: String, val lat: Double, val lon: Double, val checkInDay: Int, val nights: Int = 1, val note: String = "") {
    val position: LatLon get() = LatLon(lat, lon)
    val checkOutDay: Int get() = checkInDay + nights.coerceAtLeast(1)
}

/** Local labels and built-in checklist IDs, with no change to packing completion. */
@Serializable data class PackingBag(val id: String, val name: String, val items: List<String> = emptyList())

@Serializable data class PlannedTrip(
    val id: String,
    val name: String,
    val startDay: Int,
    val origin: PlanPlace? = null,
    val destination: PlanPlace? = null,
    val stays: List<PlanStay> = emptyList(),
    /** Bei der Packliste abgehakte Eintraege ([PackItem.name]). */
    val packed: List<String> = emptyList(),
    /** Reise mit Zelt/Wohnmobil: die Packliste enthaelt dann Campingausruestung. */
    val camping: Boolean = false,
    /** Deliberately pinned checklist items, independent of checked state. */
    val pinnedPacking: List<String> = emptyList(),
    /** Manually arranged built-in checklist IDs; filtered/seasonal rows keep their saved positions. */
    val packingOrder: List<String> = emptyList(),
    val packingBags: List<PackingBag> = emptyList(),
    /** Local next action for a packing item, independent of bag assignment and templates. */
    val packingToBuy: List<String> = emptyList(),
)

/** JSON-Speicher fuer geplante Reisen. Unlesbare Daten ergeben eine leere Liste, nie einen Absturz. */
object PlanStore {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    fun encode(trips: List<PlannedTrip>): String = json.encodeToString(trips)
    fun decode(text: String?): List<PlannedTrip> =
        if (text.isNullOrBlank()) emptyList() else runCatching {
            json.decodeFromString<List<PlannedTrip>>(text).map { trip ->
                val valid = PackItem.entries.map { it.name }.toSet()
                val toBuy = trip.packingToBuy.filter { it in valid }.distinct()
                if (toBuy.isEmpty() && trip.packingToBuy.isEmpty()) trip
                else trip.copy(packingToBuy = toBuy, packed = trip.packed.filterNot { it in toBuy })
            }
        }.getOrDefault(emptyList())
}
