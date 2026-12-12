package app.kiloquest

import app.kiloquest.nav.PackItem
import app.kiloquest.nav.PackingBag
import java.util.Locale

internal const val ALL_PACKING_BAGS = ""
internal const val UNASSIGNED_PACKING_BAG = ":unassigned"
internal const val MAX_PACKING_BAGS = 4
internal const val MAX_PACKING_BAG_NAME = 32
private val whitespace = Regex("\\s+")
private val bagId = Regex("[a-zA-Z0-9-]{1,48}")

/** Reject control/format marks, normalize whitespace, and bound persisted input. */
internal fun packingBagName(raw: String): String? =
    raw.takeIf { it.length <= 96 && it.none { c -> c.isISOControl() || c in '\u202a'..'\u202e' || c in '\u2066'..'\u2069' } }
        ?.trim()?.replace(whitespace, " ")?.takeIf { it.isNotBlank() && it.length <= MAX_PACKING_BAG_NAME }

internal fun canAddPackingBag(raw: String, bags: List<PackingBag>): Boolean =
    packingBagName(raw)?.let { name -> bags.size < MAX_PACKING_BAGS && bags.none { it.name.equals(name, true) } } == true

internal fun validPackingBags(before: List<PackingBag>, after: List<PackingBag>, available: List<PackItem>): Boolean {
    if (after.size > MAX_PACKING_BAGS || after.map { it.id }.distinct().size != after.size ||
        after.map { it.name.lowercase(Locale.ROOT) }.distinct().size != after.size ||
        after.any { !bagId.matches(it.id) || packingBagName(it.name) != it.name }
    ) return false
    val existingDormant = before.flatMap { bag -> bag.items.map { key -> bag.id to key } }.toSet()
    val eligible = available.map { it.name }.toSet()
    val known = PackItem.entries.map { it.name }.toSet()
    val assigned = HashSet<String>()
    return after.all { bag ->
        bag.items.size <= known.size && bag.items.all { key ->
            key in known && (key in eligible || (bag.id to key) in existingDormant) && assigned.add(key)
        }
    }
}

internal fun togglePackingBagItem(bags: List<PackingBag>, selected: String, item: PackItem): List<PackingBag> {
    val bag = bags.firstOrNull { it.id == selected } ?: return bags
    val inSelected = item.name in bag.items
    return bags.map {
        val kept = it.items.filterNot { key -> key == item.name }
        it.copy(items = if (it.id == selected && !inSelected) kept + item.name else kept)
    }
}

internal fun packingBagScope(selection: String, bags: List<PackingBag>, available: List<PackItem>): Set<String>? =
    when (selection) {
        ALL_PACKING_BAGS -> null
        UNASSIGNED_PACKING_BAG -> {
            val assigned = bags.flatMap { it.items }.toSet()
            available.map { it.name }.filterNot { it in assigned }.toSet()
        }
        else -> bags.firstOrNull { it.id == selection }?.items?.toSet()
    }
