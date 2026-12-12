package app.kiloquest

import app.kiloquest.nav.PackCategory
import app.kiloquest.nav.PackItem

internal const val MAX_PACKING_PINS = 4

internal enum class PackingFilter { ALL, OPEN, PACKED }

internal data class PackingSections(val pinned: List<PackItem>, val grouped: Map<PackCategory, List<PackItem>>)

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

/** UI projection of the current trip's suggested items; saved packing data stays unchanged. */
internal class PackingChecklist(private val items: List<PackItem>, packedNames: List<String>) {
    private val packed = packedNames.toSet()
    private val unpacked = items.filterNot(::isPacked)
    private val itemsByCategory = items.groupBy { it.category }

    val totalCount: Int get() = items.size
    val packedCount: Int get() = totalCount - unpacked.size
    val allPacked: Boolean get() = totalCount != 0 && unpacked.isEmpty()
    val progress: Float get() = if (totalCount == 0) 0f else packedCount.toFloat() / totalCount

    fun isPacked(item: PackItem): Boolean = item.name in packed

    fun visibleItems(filter: PackingFilter): List<PackItem> = when (filter) {
        PackingFilter.ALL -> items
        PackingFilter.OPEN -> unpacked
        PackingFilter.PACKED -> items.filter(::isPacked)
    }

    fun sections(filter: PackingFilter, pinNames: List<String>): PackingSections {
        val visible = visibleItems(filter)
        val byName = visible.associateBy { it.name }
        val pinned = pinNames.distinct().take(MAX_PACKING_PINS).mapNotNull(byName::get)
        return PackingSections(pinned, visible.filterNot { it in pinned }.groupBy { it.category })
    }

    /** Count all suggested entries in the category, independently of the visible-items filter. */
    fun categoryProgress(category: PackCategory): PackingCategoryProgress {
        val categoryItems = itemsByCategory[category].orEmpty()
        return PackingCategoryProgress(categoryItems.count(::isPacked), categoryItems.size)
    }

    /** Unchecked labels in the same category order as the visible checklist. */
    fun openItemsText(labelFor: (PackItem) -> String): String? {
        if (unpacked.isEmpty()) return null
        val byCategory = unpacked.groupBy { it.category }
        return PackCategory.entries
            .flatMap { byCategory[it].orEmpty() }
            .joinToString(separator = "\n", transform = labelFor)
    }
}
