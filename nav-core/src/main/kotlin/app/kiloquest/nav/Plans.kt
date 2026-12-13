package app.kiloquest.nav

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable data class PlanPlace(val name: String, val lat: Double, val lon: Double) {
    val position: LatLon get() = LatLon(lat, lon)
}

/** Feste Buchung: [checkInDay] als Epochentag (java.time.LocalDate.toEpochDay), [nights] Naechte. */
@Serializable data class PlanStay(val name: String, val lat: Double, val lon: Double, val checkInDay: Int, val nights: Int = 1, val note: String = "", val packingId: String? = null) {
    val position: LatLon get() = LatLon(lat, lon)
    val checkOutDay: Int get() = checkInDay + nights.coerceAtLeast(1)
}

enum class PackingSymbol { CLOTHING, WATER, CABLE, DOCUMENT }
@Serializable data class CustomPackingItem(
    val id: String,
    val label: String,
    val category: PackCategory,
    val symbol: String? = null,
    val packed: Boolean = false,
)

@Serializable data class PackingItemNotes(
    val firstNeedDay: Int? = null,
    val firstNeedStayId: String? = null,
    val validThroughDay: Int? = null,
)

const val MAX_CUSTOM_PACKING = 24
const val MAX_CUSTOM_PACKING_LABEL = 60
private val ownPackingId = Regex("own:[0-9a-f-]{36}")

internal fun packingOwnItems(items: List<CustomPackingItem>): List<CustomPackingItem> = items
    .asSequence().filter { ownPackingId.matches(it.id) && it.label.isNotBlank() && it.label.none(Char::isISOControl) }
    .distinctBy { it.id }.take(MAX_CUSTOM_PACKING).map {
        it.copy(label = it.label.trim().take(MAX_CUSTOM_PACKING_LABEL),
            symbol = it.symbol?.takeIf { value -> PackingSymbol.entries.any { icon -> icon.name == value } })
    }.toList()

fun packingDayIsSupported(day: Int): Boolean = day in -25_567..84_005 // 1900–2199 calendar range for manual notes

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
    val customPacking: List<CustomPackingItem> = emptyList(),
    val packingNotes: Map<String, PackingItemNotes> = emptyMap(),
    /** A default date in a newly created trip is not a confirmed departure. */
    val packingDepartureConfirmed: Boolean = false,
)

/** JSON-Speicher fuer geplante Reisen. Unlesbare Daten ergeben eine leere Liste, nie einen Absturz. */
object PlanStore {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    fun encode(trips: List<PlannedTrip>): String = json.encodeToString(trips)
    fun decode(text: String?): List<PlannedTrip> =
        if (text.isNullOrBlank()) emptyList() else runCatching {
            json.decodeFromString<List<PlannedTrip>>(text).map { trip ->
                val valid = PackItem.entries.map { it.name }.toSet()
                val custom = packingOwnItems(trip.customPacking)
                val notes = trip.packingNotes.filterKeys { key -> key in valid || custom.any { it.id == key } }
                    .mapValues { (_, note) ->
                        val stayId = note.firstNeedStayId?.takeIf { value -> value.isNotBlank() && value.length <= 64 }
                        PackingItemNotes(
                            firstNeedDay = note.firstNeedDay?.takeIf { stayId == null && packingDayIsSupported(it) },
                            firstNeedStayId = stayId,
                            validThroughDay = note.validThroughDay?.takeIf(::packingDayIsSupported),
                        )
                    }.filterValues { it != PackingItemNotes() }
                trip.copy(customPacking = custom, packingNotes = notes)
            }
        }.getOrDefault(emptyList())
}
