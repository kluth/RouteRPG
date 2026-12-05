package app.kiloquest

import app.kiloquest.nav.PackCategory
import app.kiloquest.nav.PackContext
import app.kiloquest.nav.PackItem
import app.kiloquest.nav.PackingList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PackingChecklistTest {
    private val context = PackContext(null, 4, 0, 0, smallKids = false, camping = false)
    private val items = PackingList.build(context)

    @Test fun undoRestoresAnItemHiddenByTheOpenFilter() {
        val suggestions = listOf(PackItem.ID_PAPERS, PackItem.MEDICINE)
        val before = listOf(PackItem.MEDICINE.name)
        val undo = PackingUndo.capture("trip", PackItem.ID_PAPERS, before)
        assertTrue(PackingChecklist(suggestions, undo.after).visibleItems(PackingFilter.OPEN).isEmpty())

        val restored = undo.restoreIfCurrent("trip", undo.after)
        assertEquals(before, restored)
        assertEquals(listOf(PackItem.ID_PAPERS), PackingChecklist(suggestions, checkNotNull(restored)).visibleItems(PackingFilter.OPEN))
        assertNull(undo.restoreIfCurrent("trip", restored))
    }

    @Test fun undoRestoresOriginalOrderAndDuplicateValuesWhenUnchecking() {
        val names = listOf(PackItem.MEDICINE.name, "OLD_ITEM", PackItem.MEDICINE.name)
        val undo = PackingUndo.capture("trip", PackItem.MEDICINE, names)
        assertEquals(listOf("OLD_ITEM"), undo.after)
        assertEquals(names, undo.restoreIfCurrent("trip", undo.after))
    }

    @Test fun undoRejectsOtherPlansAndChangedPackingValues() {
        val undo = PackingUndo.capture("trip", PackItem.MEDICINE, listOf("OLD_ITEM"))
        assertNull(undo.restoreIfCurrent(null, undo.after))
        assertNull(undo.restoreIfCurrent("other-trip", undo.after))
        assertNull(undo.restoreIfCurrent("trip", undo.after + PackItem.ID_PAPERS.name))
        assertNull(undo.restoreIfCurrent("trip", undo.after.reversed()))
    }

    @Test fun onlyUnpackedHidesCheckedItemsAndKeepsSuggestionOrder() {
        val checked = listOf(PackItem.ID_PAPERS.name, PackItem.MEDICINE.name)
        val checklist = PackingChecklist(items, checked)

        assertEquals(2, checklist.packedCount)
        assertEquals(items.size, checklist.totalCount)
        assertEquals(2f / items.size, checklist.progress, 0f)
        assertEquals(items, checklist.visibleItems(PackingFilter.ALL))
        assertEquals(items.filterNot { it.name in checked }, checklist.visibleItems(PackingFilter.OPEN))
        assertFalse(checklist.allPacked)
    }

    @Test fun onlyPackedKeepsSuggestionOrderAndFullCategoryProgress() {
        val suggestions = listOf(PackItem.ID_PAPERS, PackItem.BOOKINGS, PackItem.MEDICINE)
        val checked = listOf(PackItem.MEDICINE.name, PackItem.ID_PAPERS.name, PackItem.ID_PAPERS.name, "OLD_ITEM")
        val checklist = PackingChecklist(suggestions, checked)

        assertEquals(listOf(PackItem.ID_PAPERS, PackItem.MEDICINE), checklist.visibleItems(PackingFilter.PACKED))
        assertEquals(PackingCategoryProgress(1, 2), checklist.categoryProgress(PackCategory.DOCUMENTS))
        assertEquals(PackingCategoryProgress(1, 1), checklist.categoryProgress(PackCategory.HEALTH))
        assertEquals(2, checklist.packedCount)
        assertEquals(3, checklist.totalCount)
        assertEquals("Buchungen", checklist.openItemsText { if (it == PackItem.BOOKINGS) "Buchungen" else error("packed") })
    }

    @Test fun uncheckingTheLastPackedItemMakesTheFilterEmptyAndUndoRestoresIt() {
        val suggestions = listOf(PackItem.ID_PAPERS, PackItem.BOOKINGS)
        val before = listOf(PackItem.ID_PAPERS.name, "OLD_ITEM", PackItem.ID_PAPERS.name)
        val undo = PackingUndo.capture("trip", PackItem.ID_PAPERS, before)
        val unchecked = PackingChecklist(suggestions, undo.after)

        assertTrue(unchecked.visibleItems(PackingFilter.PACKED).isEmpty())
        assertFalse(unchecked.allPacked)
        assertEquals(suggestions, unchecked.visibleItems(PackingFilter.OPEN))
        assertNull(undo.restoreIfCurrent("other-trip", undo.after))
        val restored = checkNotNull(undo.restoreIfCurrent("trip", undo.after))
        assertEquals(before, restored)
        assertEquals(listOf(PackItem.ID_PAPERS), PackingChecklist(suggestions, restored).visibleItems(PackingFilter.PACKED))
    }

    @Test fun progressIgnoresDuplicatesAndItemsNoLongerSuggested() {
        val checked = listOf(PackItem.ID_PAPERS.name, PackItem.ID_PAPERS.name, PackItem.TENT_GEAR.name, "OLD_ITEM")
        assertEquals(1, PackingChecklist(items, checked).packedCount)
        assertEquals(2, PackingChecklist(PackingList.build(context.copy(camping = true)), checked).packedCount)
    }

    @Test fun categoryCountsRemainBasedOnFullChecklistWhenPackedEntriesAreHidden() {
        val suggestions = listOf(PackItem.ID_PAPERS, PackItem.BOOKINGS, PackItem.MEDICINE)
        val checked = listOf(PackItem.ID_PAPERS.name, PackItem.ID_PAPERS.name, PackItem.TENT_GEAR.name)
        val checklist = PackingChecklist(suggestions, checked)

        assertEquals(listOf(PackItem.BOOKINGS, PackItem.MEDICINE), checklist.visibleItems(PackingFilter.OPEN))
        assertEquals(PackingCategoryProgress(1, 2), checklist.categoryProgress(PackCategory.DOCUMENTS))
        assertEquals(PackingCategoryProgress(0, 1), checklist.categoryProgress(PackCategory.HEALTH))
        assertEquals(PackingCategoryProgress(0, 0), checklist.categoryProgress(PackCategory.CAMPING))
        assertEquals(1, checklist.packedCount)
        assertEquals(3, checklist.totalCount)
    }

    @Test fun copyContainsOnlyOpenLocalizedLabelsInDisplayOrder() {
        val suggestions = listOf(PackItem.CHARGERS, PackItem.MEDICINE, PackItem.ID_PAPERS)
        val checklist = PackingChecklist(suggestions, listOf(PackItem.MEDICINE.name))
        val labels = mapOf(PackItem.ID_PAPERS to "Ausweise", PackItem.CHARGERS to "Ladekabel")
        assertEquals("Ausweise\nLadekabel", checklist.openItemsText(labels::getValue))
    }

    @Test fun copyReturnsNullWhenNoItemsAreOpen() {
        val complete = PackingChecklist(items, items.map { it.name })
        val empty = PackingChecklist(emptyList(), emptyList())
        assertNull(complete.openItemsText { error("Must not resolve a packed label") })
        assertNull(empty.openItemsText { error("Must not resolve a missing label") })
    }

    @Test fun completedAndEmptyListsAreDifferent() {
        val complete = PackingChecklist(items, items.map { it.name })
        val empty = PackingChecklist(emptyList(), items.map { it.name })
        assertTrue(complete.allPacked)
        assertEquals(1f, complete.progress, 0f)
        assertTrue(complete.visibleItems(PackingFilter.OPEN).isEmpty())
        assertFalse(empty.allPacked)
        assertEquals(0f, empty.progress, 0f)
        assertTrue(empty.visibleItems(PackingFilter.OPEN).isEmpty())
    }
}
