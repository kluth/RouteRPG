package app.kiloquest

import app.kiloquest.nav.CustomPackingItem
import app.kiloquest.nav.MAX_CUSTOM_PACKING
import app.kiloquest.nav.MAX_CUSTOM_PACKING_LABEL
import app.kiloquest.nav.PackCategory
import app.kiloquest.nav.PackingItemNotes
import app.kiloquest.nav.PackingSymbol
import app.kiloquest.nav.PlanStay
import app.kiloquest.nav.PlannedTrip
import app.kiloquest.nav.packingDayIsSupported
import java.util.UUID

internal sealed interface PackingNeedEdit {
    data object Clear : PackingNeedEdit
    data class Day(val value: Int) : PackingNeedEdit
    data class Stay(val index: Int, val expected: PlanStay) : PackingNeedEdit
}

internal sealed interface PackingNeed {
    data class Day(val value: Int) : PackingNeed
    data class Stay(val value: PlanStay) : PackingNeed
    data object Unknown : PackingNeed
}

internal enum class PackingExpiry { UNKNOWN, BEFORE, ON_OR_AFTER }

internal fun packingExpiry(trip: PlannedTrip, validThrough: Int): PackingExpiry = when {
    !trip.packingDepartureConfirmed || !packingDayIsSupported(trip.startDay) -> PackingExpiry.UNKNOWN
    validThrough < trip.startDay -> PackingExpiry.BEFORE
    else -> PackingExpiry.ON_OR_AFTER
}

internal fun packingNeed(trip: PlannedTrip, notes: PackingItemNotes): PackingNeed? {
    notes.firstNeedStayId?.let { id ->
        return trip.stays.singleOrNull { it.packingId == id }?.let(PackingNeed::Stay) ?: PackingNeed.Unknown
    }
    return notes.firstNeedDay?.let {
        if (it >= trip.startDay) PackingNeed.Day(it) else PackingNeed.Unknown
    }
}

/** Only an explicit edit assigns a stable ID to an existing, older stay. */
internal fun packingEditNeed(trip: PlannedTrip, id: String, edit: PackingNeedEdit): PlannedTrip? {
    val note = trip.packingNotes[id] ?: PackingItemNotes()
    return when (edit) {
        PackingNeedEdit.Clear -> trip.withPackingNotes(id, note.copy(firstNeedDay = null, firstNeedStayId = null))
        is PackingNeedEdit.Day -> {
            if (!packingDayIsSupported(edit.value) || edit.value < trip.startDay) null
            else trip.withPackingNotes(id, note.copy(firstNeedDay = edit.value, firstNeedStayId = null))
        }
        is PackingNeedEdit.Stay -> {
            val stay = trip.stays.getOrNull(edit.index)?.takeIf { it == edit.expected } ?: return null
            val previousId = stay.packingId?.takeIf { it.isNotBlank() && it.length <= 64 }
            if (previousId != null && trip.stays.count { it.packingId == previousId } != 1) return null
            val stable = previousId ?: UUID.randomUUID().toString()
            trip.copy(stays = trip.stays.mapIndexed { i, value -> if (i == edit.index) stay.copy(packingId = stable) else value })
                .withPackingNotes(id, note.copy(firstNeedDay = null, firstNeedStayId = stable))
        }
    }
}

internal fun packingEditExpiry(trip: PlannedTrip, id: String, day: Int?): PlannedTrip? {
    if (day != null && !packingDayIsSupported(day)) return null
    return trip.withPackingNotes(id, (trip.packingNotes[id] ?: PackingItemNotes()).copy(validThroughDay = day))
}

private fun PlannedTrip.withPackingNotes(id: String, note: PackingItemNotes): PlannedTrip =
    copy(packingNotes = if (note == PackingItemNotes()) packingNotes - id else packingNotes + (id to note))

internal fun packingAddCustom(trip: PlannedTrip, label: String, category: PackCategory, symbol: PackingSymbol?): PlannedTrip? {
    val name = label.trim()
    if (name.length !in 1..MAX_CUSTOM_PACKING_LABEL || name.any { it.isISOControl() } ||
        trip.customPacking.size >= MAX_CUSTOM_PACKING) return null
    return trip.copy(customPacking = trip.customPacking + CustomPackingItem("own:${UUID.randomUUID()}", name, category, symbol?.name))
}

internal fun packingSetSymbol(trip: PlannedTrip, id: String, symbol: PackingSymbol?): PlannedTrip? =
    trip.mapCustom(id) { it.copy(symbol = symbol?.name) }

internal fun packingToggleCustom(trip: PlannedTrip, id: String): PlannedTrip? =
    trip.mapCustom(id) { it.copy(packed = !it.packed) }

internal fun packingRemoveCustom(trip: PlannedTrip, id: String): PlannedTrip? =
    trip.takeIf { it.customPacking.any { item -> item.id == id } }?.copy(
        customPacking = trip.customPacking.filterNot { it.id == id }, packingNotes = trip.packingNotes - id,
    )

private inline fun PlannedTrip.mapCustom(id: String, transform: (CustomPackingItem) -> CustomPackingItem): PlannedTrip? =
    takeIf { customPacking.any { it.id == id } }?.copy(customPacking = customPacking.map {
        if (it.id == id) transform(it) else it
    })
