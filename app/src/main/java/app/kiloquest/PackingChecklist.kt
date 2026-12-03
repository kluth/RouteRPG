package app.kiloquest

import app.kiloquest.nav.PackItem

/** UI projection of the current trip's suggested items; saved packing data stays unchanged. */
internal class PackingChecklist(private val items: List<PackItem>, packedNames: List<String>) {
    private val packed = packedNames.toSet()
    private val unpacked = items.filterNot(::isPacked)

    val totalCount: Int get() = items.size
    val packedCount: Int get() = totalCount - unpacked.size
    val allPacked: Boolean get() = totalCount != 0 && unpacked.isEmpty()
    val progress: Float get() = if (totalCount == 0) 0f else packedCount.toFloat() / totalCount

    fun isPacked(item: PackItem): Boolean = item.name in packed

    fun visibleItems(onlyUnpacked: Boolean): List<PackItem> = if (onlyUnpacked) unpacked else items
}
