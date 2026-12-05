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
            assertEquals(ids, filter.groupedDays(entries).flatMap { (_, list) -> list.map { it.id } })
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
            DiaryFilter.PHOTO.groupedDays(entries).map { (day, list) -> day to list.map { it.id } },
        )
    }

    @Test
    fun choosingOldestFirstOnlyChangesDayOrderAfterFilteringAndSearch() {
        val early = entry("early", "STORY", 1, 10).copy(title = "Früher am See")
        val laterMorning = entry("later-morning", "STORY", 3, 30).copy(title = "Am See")
        val laterEvening = entry("later-evening", "STORY", 3, 31).copy(text = "See im Abendlicht")
        val unrelated = entry("unrelated", "STORY", 2, 20)
        val filteredKind = entry("photo", "PHOTO", 2, 21).copy(title = "See")
        val rows = listOf(laterEvening, unrelated, early, filteredKind, laterMorning)
        val ascending = listOf(1 to listOf(early), 3 to listOf(laterMorning, laterEvening))

        assertEquals(ascending, DiaryFilter.STORY.groupedDays(rows, "see", newestFirst = false))
        assertEquals(ascending.asReversed(), DiaryFilter.STORY.groupedDays(rows, "see"))
    }

    @Test
    fun allKeepsUnrecognizedEntriesWhileSpecificFiltersCanBeEmpty() {
        val entry = entry("older-schema", "CUSTOM_EVENT", 1, 10)
        assertEquals(listOf(1 to listOf(entry)), DiaryFilter.ALL.groupedDays(listOf(entry)))
        assertTrue(DiaryFilter.PHOTO.groupedDays(listOf(entry)).isEmpty())
        assertTrue(DiaryFilter.ALL.groupedDays(emptyList()).isEmpty())
    }
    @Test
    fun searchCombinesWordsAcrossTitleAndStoryAndRespectsKindFilter() {
        val story = entry("story", "STORY", 2, 20).copy(title = "München", text = "Ein Ausflug zur Straße der Sterne")
        val photo = entry("photo", "PHOTO", 3, 30).copy(title = "München")
        val diary = listOf(story, photo)

        assertEquals(listOf(2 to listOf(story)), DiaryFilter.ALL.groupedDays(diary, " MUNCHEN   STRASSE "))
        assertEquals(listOf(2 to listOf(story)), DiaryFilter.STORY.groupedDays(diary, "sterne München"))
        assertTrue(DiaryFilter.PHOTO.groupedDays(diary, "sterne").isEmpty())
        assertEquals(DiaryFilter.ALL.groupedDays(diary), DiaryFilter.ALL.groupedDays(diary, "  "))
    }

    @Test
    fun favoritesIntersectSearchAndCategoryWithoutHidingOtherEntriesByDefault() {
        val regular = entry("regular", "STORY", 1, 10).copy(title = "Früher am See")
        val story = entry("story", "STORY", 3, 31).copy(title = "Am See", favorite = true)
        val photo = entry("photo", "PHOTO", 2, 20).copy(title = "Am See", text = "private.jpg", favorite = true)
        val rows = listOf(photo, regular, story)
        assertEquals(listOf(3 to listOf(story), 1 to listOf(regular)), DiaryFilter.STORY.groupedDays(rows, "see"))
        assertEquals(listOf(3 to listOf(story)), DiaryFilter.STORY.groupedDays(rows, "see", favoritesOnly = true))
        assertEquals(listOf(2 to listOf(photo), 3 to listOf(story)),
            DiaryFilter.ALL.groupedDays(rows, "see", newestFirst = false, favoritesOnly = true))
        assertTrue(DiaryFilter.PHOTO.groupedDays(rows, "private.jpg", favoritesOnly = true).isEmpty())
    }

    @Test
    fun photoCanMatchCaptionButNeverInternalFileNames() {
        val photo = entry("photo", "PHOTO", 3, 30).copy(title = "Aachen", text = "rear-123.jpg|front-123.jpg")

        assertEquals(listOf(3 to listOf(photo)), DiaryFilter.PHOTO.groupedDays(listOf(photo), "AACHEN"))
        assertTrue(DiaryFilter.ALL.groupedDays(listOf(photo), "rear-123").isEmpty())
    }
}
