package app.kiloquest

import app.kiloquest.nav.DiaryEntry
import app.kiloquest.nav.DiaryKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiaryFilterTest {
    private fun entry(id: String, kind: String, day: Int, at: Long) =
        DiaryEntry(id, at, day, kind, id)

    @Test
    fun eachKnownKindMatchesExactlyOneSpecificFilter() {
        val entries = DiaryKind.entries.mapIndexed { i, kind -> entry(kind.name, kind.name, 1, i.toLong()) }
        val assignments = mapOf(
            DiaryFilter.PHOTO to listOf("PHOTO"),
            DiaryFilter.STORY to listOf("STORY"),
            DiaryFilter.QUEST to listOf("QUEST"),
            DiaryFilter.STICKER to listOf("STICKER"),
            DiaryFilter.TRAVEL to listOf("TRIP_START", "COUNTRY", "ARRIVAL"),
        )
        assignments.forEach { (filter, ids) ->
            assertEquals(ids, filter.byNewestDay(entries).flatMap { (_, list) -> list.map { it.id } })
        }
    }

    @Test
    fun filtersOmitNonMatchingDaysAndKeepChronologicalOrderWithinEachDay() {
        val entries = listOf(
            entry("later", "PHOTO", 4, 42),
            entry("story-only", "STORY", 3, 30),
            entry("earlier", "PHOTO", 4, 41),
            entry("oldest", "PHOTO", 1, 10),
        )
        assertEquals(
            listOf(4 to listOf("earlier", "later"), 1 to listOf("oldest")),
            DiaryFilter.PHOTO.byNewestDay(entries).map { (day, list) -> day to list.map { it.id } },
        )
    }

    @Test
    fun allKeepsUnrecognizedEntriesWhileSpecificFiltersCanBeEmpty() {
        val entry = entry("older-schema", "CUSTOM_EVENT", 1, 10)
        assertEquals(listOf(1 to listOf(entry)), DiaryFilter.ALL.byNewestDay(listOf(entry)))
        assertTrue(DiaryFilter.PHOTO.byNewestDay(listOf(entry)).isEmpty())
        assertTrue(DiaryFilter.ALL.byNewestDay(emptyList()).isEmpty())
    }
}
