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

const val MAX_PACKING_QUANTITY = 99
@Serializable data class PackingQuantity(val target: Int, val count: Int) {
    val complete: Boolean get() = count >= target
}

/** Preset local group labels, not identities, account links, or notifications. */
enum class PackingRole { ADULTS, PASSENGERS, TOGETHER }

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
    /** Only explicit targets above one; binary v1 rows keep using [packed]. */
    val packingQuantities: Map<String, PackingQuantity> = emptyMap(),
    /** Local per-trip group assignment by existing built-in item ID. */
    val packingRoles: Map<String, String> = emptyMap(),
    /** Explicitly not needed for this trip; preserves the underlying completion and purchase state. */
    val packingNotNeeded: List<String> = emptyList(),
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
                val quantities = trip.packingQuantities.filterKeys { it in valid }.mapNotNull { (key, saved) ->
                    if (saved.target !in 2..MAX_PACKING_QUANTITY) null
                    else key to saved.copy(count = if (key in toBuy) 0 else saved.count.coerceIn(0, saved.target))
                }.toMap()
                val packed = trip.packed.filterNot { it in toBuy || quantities[it]?.complete == false } +
                    quantities.entries.mapNotNull { (key, value) -> key.takeIf { value.complete && key !in trip.packed } }
                val roles = trip.packingRoles.filter { (key, role) -> key in valid && PackingRole.entries.any { it.name == role } }
                val notNeeded = trip.packingNotNeeded.filter { it in valid }.distinct()
                trip.copy(packingToBuy = toBuy, packingQuantities = quantities, packed = packed,
                    packingRoles = roles, packingNotNeeded = notNeeded)
            }
        }.getOrDefault(emptyList())
}
