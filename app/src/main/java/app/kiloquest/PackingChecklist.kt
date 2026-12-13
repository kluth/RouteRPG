package app.kiloquest

import app.kiloquest.nav.PackCategory
import app.kiloquest.nav.PackItem
import app.kiloquest.nav.PackingQuantity

internal const val MAX_PACKING_PINS = 4

internal enum class PackingFilter { ALL, OPEN, PACKED, TO_BUY, NOT_NEEDED }

internal data class PackingSections(
    val pinned: List<PackItem>, val grouped: Map<PackCategory, List<PackItem>>,
    val notNeeded: List<PackItem> = emptyList(),
)

internal data class PackingCategoryProgress(val packedCount: Int, val totalCount: Int)

/** An in-memory, optimistic undo for the most recent packing row edit. */
internal class PackingUndo private constructor(
    private val planId: String,
    val item: PackItem,
    private val before: List<String>,
    val after: List<String>,
) {
    fun restoreIfCurrent(openPlanId: String?, packedNames: List<String>): List<String>? =
        before.takeIf { openPlanId == planId && packedNames == after }

    companion object {
        fun capture(planId: String, item: PackItem, packedNames: List<String>): PackingUndo {
            val before = packedNames.toList()
            val after = if (item.name in before) before.filterNot { it == item.name } else before + item.name
            return PackingUndo(planId, item, before, after)
        }
    }
}

/** Preserve every known saved identity; new suggestions append to their own category. */
internal fun packingOrderIds(available: List<PackItem>, saved: List<String>): List<String> {
    val byId = PackItem.entries.associateBy { it.name }
    val ordered = (saved.mapNotNull(byId::get) + available).distinct()
    return PackCategory.entries.flatMap { category -> ordered.filter { it.category == category } }.map { it.name }
}

/** Move only among existing rows in the selected category; absent rows retain their slots. */
internal fun movePackingOrder(
    order: List<String>, available: List<PackItem>, item: PackItem, step: Int,
): List<String>? {
    if (item !in available || step !in listOf(-1, 1)) return null
    val inGroup = order.filter { key -> available.any { it.name == key && it.category == item.category } }
    val other = inGroup.getOrNull(inGroup.indexOf(item.name) + step) ?: return null
    val left = order.indexOf(item.name)
    val right = order.indexOf(other)
    if (left < 0 || right < 0) return null
    return order.toMutableList().apply { this[left] = other; this[right] = item.name }
}

/** UI projection of the current trip's suggested items; saved packing data stays unchanged. */
internal class PackingChecklist(
    available: List<PackItem>, packedNames: List<String>, savedOrder: List<String> = emptyList(),
    toBuyNames: List<String> = emptyList(),
    private val quantities: Map<String, PackingQuantity> = emptyMap(),
    notNeededNames: List<String> = emptyList(),
) {
    private val byName = available.associateBy { it.name }
    private val items = packingOrderIds(available, savedOrder).mapNotNull(byName::get)
    private val toBuy = toBuyNames.toSet()
    private val packed = packedNames.toSet() - toBuy
    private val notNeeded = PackItem.entries.filter { it.name in notNeededNames }.map { it.name }.toSet()
    private val dormantNotNeeded = PackItem.entries.filter { it.name in notNeeded && it.name !in byName }
    private val required = items.filterNot(::isNotNeeded)
    private val unpacked = required.filterNot(::isPacked)
    private val open = unpacked.filterNot(::needsPurchase)
    private val itemsByCategory = required.groupBy { it.category }

    val availableCount: Int get() = items.size
    val totalCount: Int get() = required.size
    val notNeededCount: Int get() = availableCount - totalCount
    val recordedNotNeededCount: Int get() = notNeeded.size
    val packedCount: Int get() = totalCount - unpacked.size
    val allPacked: Boolean get() = totalCount != 0 && unpacked.isEmpty()
    val progress: Float get() = if (totalCount == 0) 0f else packedCount.toFloat() / totalCount

    fun quantity(item: PackItem): PackingQuantity = quantities[item.name]?.let {
        if (item.name in toBuy) it.copy(count = 0) else it
    } ?: PackingQuantity(1, if (item.name in packed) 1 else 0)

    fun isSuggested(item: PackItem): Boolean = item.name in byName
    fun isNotNeeded(item: PackItem): Boolean = item.name in notNeeded
    fun isPacked(item: PackItem): Boolean = !isNotNeeded(item) && quantity(item).complete
    fun needsPurchase(item: PackItem): Boolean = !isNotNeeded(item) && item.name in toBuy

    fun visibleItems(filter: PackingFilter): List<PackItem> = when (filter) {
        PackingFilter.ALL -> items
        PackingFilter.OPEN -> open
        PackingFilter.PACKED -> required.filter(::isPacked)
        PackingFilter.TO_BUY -> required.filter(::needsPurchase)
        PackingFilter.NOT_NEEDED -> items.filter(::isNotNeeded) + dormantNotNeeded
    }

    fun sections(filter: PackingFilter, pinNames: List<String>, scope: Set<String>? = null): PackingSections {
        val visible = visibleItems(filter).filter { scope == null || it.name in scope }
        val (omitted, needed) = visible.partition(::isNotNeeded)
        val byName = needed.associateBy { it.name }
        val pinned = pinNames.distinct().take(MAX_PACKING_PINS).mapNotNull(byName::get)
        return PackingSections(pinned, needed.filterNot { it in pinned }.groupBy { it.category }, omitted)
    }

    /** Count all suggested entries in the category, independently of the visible-items filter. */
    fun categoryProgress(category: PackCategory, scope: Set<String>? = null): PackingCategoryProgress {
        val categoryItems = itemsByCategory[category].orEmpty().filter { scope == null || it.name in scope }
        return PackingCategoryProgress(categoryItems.count(::isPacked), categoryItems.size)
    }

    /** Unchecked labels in the same category order as the visible checklist. */
    fun openItemsText(labelFor: (PackItem) -> String): String? {
        if (open.isEmpty()) return null
        val byCategory = open.groupBy { it.category }
        return PackCategory.entries
            .flatMap { byCategory[it].orEmpty() }
            .joinToString(separator = "\n", transform = labelFor)
    }
}
