package app.kiloquest

import app.kiloquest.nav.DiaryEntry
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiaryDateRangeTest {
    private val today = LocalDate.of(2026, 3, 31).toEpochDay().toInt()

    private fun e(id: String, delta: Int, kind: String = "STORY", favorite: Boolean = false, at: Long = 1L) =
        DiaryEntry(id, at, today + delta, kind, id, favorite = favorite)

    @Test fun sevenDaysIncludesTodayAndExactlySixPrecedingDays() {
        val window = DiaryDateRange.LAST_7
        assertTrue(window.includes(today, today))
        assertTrue(window.includes(today - 6, today))
        assertFalse(window.includes(today - 7, today))
    }

    @Test fun thirtyDaysCrossesMonthBoundaryAndIncludesExactlyTwentyNinePrecedingDays() {
        val window = DiaryDateRange.LAST_30
        assertTrue(window.includes(today - 29, today))
        assertFalse(window.includes(today - 30, today))
    }

    @Test fun restrictedRangesDoNotIncludeFutureCalendarDays() {
        assertFalse(DiaryDateRange.LAST_7.includes(today + 1, today))
        assertFalse(DiaryDateRange.LAST_30.includes(today + 1, today))
    }

    @Test fun allDatesPreservesImportedFutureAndOldEntriesIncludingUnrecognizedKind() {
        val entries = listOf(e("older", -150, "OTHER"), e("future", 1))
        assertEquals(
            DiaryFilter.ALL.groupedDays(entries),
            DiaryFilter.ALL.groupedDays(entries, dateRange = DiaryDateRange.ALL, today = today),
        )
        assertEquals(2, DiaryFilter.ALL.groupedDays(entries).sumOf { it.second.size })
    }

    @Test fun dateRangeIntersectsCategoryQueryAndFavorites() {
        val match = e("Über Köln", -3, favorite = true)
        val rows = listOf(
            e("Köln, before", -25, favorite = true),
            e("Köln, wrong kind", -1, kind = "PHOTO", favorite = true),
            e("Duisburg", -2, favorite = true),
            e("Köln, not favorite", 0),
            match,
        )
        val result = DiaryFilter.STORY.groupedDays(
            rows, "koln", favoritesOnly = true, dateRange = DiaryDateRange.LAST_7, today = today,
        )
        assertEquals(listOf(match.day to listOf(match)), result)
    }

    @Test fun sortingChangesDayOrderOnlyAndKeepsSameDaySequence() {
        val earlier = e("earlier", -3)
        val first = e("first", -2, at = 2L)
        val second = e("second", -2, at = 3L)
        val rows = listOf(second, first, earlier, e("out", -12))
        val ascending = listOf(earlier.day to listOf(earlier), first.day to listOf(first, second))
        assertEquals(
            ascending,
            DiaryFilter.ALL.groupedDays(rows, newestFirst = false, dateRange = DiaryDateRange.LAST_7, today = today),
        )
        assertEquals(
            ascending.asReversed(),
            DiaryFilter.ALL.groupedDays(rows, newestFirst = true, dateRange = DiaryDateRange.LAST_7, today = today),
        )
    }

    @Test fun dateFilterKeepsAllPhotosWithinAnIncludedDay() {
        val photos = listOf(e("first", -6, "PHOTO", at = 10L), e("second", -6, "PHOTO", at = 11L))
        val rows = photos + listOf(e("photo before", -7, "PHOTO"), e("story", -6))
        assertEquals(
            listOf(today - 6 to photos),
            DiaryFilter.PHOTO.groupedDays(rows, dateRange = DiaryDateRange.LAST_7, today = today),
        )
    }

    @Test fun dateComparisonIsSafeForExtremeImportedDays() {
        assertFalse(DiaryDateRange.LAST_7.includes(Int.MAX_VALUE, Int.MIN_VALUE))
        assertFalse(DiaryDateRange.LAST_7.includes(Int.MIN_VALUE, Int.MAX_VALUE))
    }
}
