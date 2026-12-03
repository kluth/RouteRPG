package app.kiloquest

import app.kiloquest.nav.PackContext
import app.kiloquest.nav.PackItem
import app.kiloquest.nav.PackingList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PackingChecklistTest {
    private val context = PackContext(null, 4, 0, 0, smallKids = false, camping = false)
    private val items = PackingList.build(context)

    @Test fun onlyUnpackedHidesCheckedItemsAndKeepsSuggestionOrder() {
        val checked = listOf(PackItem.ID_PAPERS.name, PackItem.MEDICINE.name)
        val checklist = PackingChecklist(items, checked)

        assertEquals(2, checklist.packedCount)
        assertEquals(items.size, checklist.totalCount)
        assertEquals(2f / items.size, checklist.progress, 0f)
        assertEquals(items, checklist.visibleItems(onlyUnpacked = false))
        assertEquals(items.filterNot { it.name in checked }, checklist.visibleItems(onlyUnpacked = true))
        assertFalse(checklist.allPacked)
    }

    @Test fun progressIgnoresDuplicatesAndItemsNoLongerSuggested() {
        val checked = listOf(PackItem.ID_PAPERS.name, PackItem.ID_PAPERS.name, PackItem.TENT_GEAR.name, "OLD_ITEM")
        assertEquals(1, PackingChecklist(items, checked).packedCount)
        assertEquals(2, PackingChecklist(PackingList.build(context.copy(camping = true)), checked).packedCount)
    }

    @Test fun completedAndEmptyListsAreDifferent() {
        val complete = PackingChecklist(items, items.map { it.name })
        val empty = PackingChecklist(emptyList(), items.map { it.name })
        assertTrue(complete.allPacked)
        assertEquals(1f, complete.progress, 0f)
        assertTrue(complete.visibleItems(onlyUnpacked = true).isEmpty())
        assertFalse(empty.allPacked)
        assertEquals(0f, empty.progress, 0f)
        assertTrue(empty.visibleItems(onlyUnpacked = true).isEmpty())
    }
}
