package app.kiloquest

import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class BundledStoryPlaybackTest {
    private val manuscript = BundledStory(1, Locale.ENGLISH, "A green owl. A silver key. A soft light.")
    private class Fixture {
        var cursor: BundledStoryCursor? = null
        var state = SeriesPlaybackUi.READY
        var allowed = true
        var stopped = 0
        val commands = mutableListOf<Pair<String, String>>()
        val finished = mutableListOf<Int>()
        fun machine() = BundledStoryPlayback({ cursor }, { cursor = it },
            { line, _, token -> commands += line to token; allowed }, { stopped++ }, { state = it }, finished::add)
    }

    @Test fun onlySuccessfulDoneMovesCursorAndFreshMachineNeedsExplicitChoice() {
        val f = Fixture()
        val player = f.machine()
        assertTrue(f.commands.isEmpty())
        player.start(manuscript, fromBeginning = false)
        val oldFirst = f.commands.last().second
        assertNull(f.cursor)
        player.callback(oldFirst, done = true)
        val oldSecond = f.commands.last().second
        assertEquals(1, f.cursor?.next)
        player.pause()
        assertEquals(1, f.stopped)
        player.callback(oldSecond, done = true)
        assertEquals(1, f.cursor?.next)
        val restartedProcess = f.machine()
        assertEquals(SeriesPlaybackUi.RESUME, restartedProcess.stateFor(manuscript))
        assertEquals(2, f.commands.size)
        restartedProcess.start(manuscript, fromBeginning = false)
        assertEquals(manuscript.sections[1], f.commands.last().first)
        restartedProcess.callback(oldSecond, done = true)
        assertEquals(1, f.cursor?.next)
        restartedProcess.callback(f.commands.last().second, done = true)
        assertEquals(2, f.cursor?.next)
        assertTrue(f.finished.isEmpty())
        restartedProcess.callback(f.commands.last().second, done = true)
        assertNull(f.cursor)
        assertEquals(listOf(1), f.finished)
    }

    @Test fun languageOrContentRevisionNeedsExplicitRestartAndDoesNotPersistText() {
        val f = Fixture()
        f.cursor = BundledStoryCursor(1, manuscript.key, 1)
        assertEquals(f.cursor, BundledStoryCursor.decode(f.cursor?.encode()))
        assertFalse(f.cursor!!.encode().contains("owl"))
        assertNull(BundledStoryCursor.decode("1:. A green owl.:1"))
        val player = f.machine()
        val edited = BundledStory(1, Locale.ENGLISH, "An orange owl. A golden key.")
        assertEquals(SeriesPlaybackUi.EDITED, player.stateFor(edited))
        assertEquals(SeriesPlaybackUi.EDITED, player.stateFor(BundledStory(1, Locale.GERMAN, "A green owl. A silver key. A soft light.")))
        player.start(edited, fromBeginning = false)
        assertTrue(f.commands.isEmpty())
        player.start(edited, fromBeginning = true)
        assertEquals(edited.sections[0], f.commands.single().first)
        assertNull(f.cursor)
        assertTrue(f.finished.isEmpty())
    }

    @Test fun stopErrorAndMissingOfflineVoiceDoNotMoveExistingCursor() {
        val f = Fixture()
        f.cursor = BundledStoryCursor(1, manuscript.key, 1)
        val player = f.machine()
        player.start(manuscript, fromBeginning = false)
        player.callback(f.commands.last().second, done = false)
        assertEquals(SeriesPlaybackUi.RESUME, f.state)
        player.start(manuscript, fromBeginning = false)
        player.callback(f.commands.last().second, done = false, failed = true)
        assertEquals(SeriesPlaybackUi.VOICE_MISSING, f.state)
        f.allowed = false
        player.start(manuscript, fromBeginning = false)
        assertEquals(SeriesPlaybackUi.VOICE_MISSING, f.state)
        assertEquals(1, f.cursor!!.next)
        assertTrue(f.finished.isEmpty())
    }

    @Test fun replayUsesOnlyCompletedEpisodesAndNeverWritesOrClearsTheNextStoryCursor() {
        val cursor = BundledStoryCursor(2, manuscript.key, 1)
        var reread = 0
        var stopped = 0
        val commands = mutableListOf<Pair<String, String>>()
        val p = BundledStoryPlayback({ cursor }, { fail("Replay wrote progression") },
            { line, _, token -> commands.add(line to token) }, { stopped++ }, {},
            { fail("Replay incremented completion") }, { reread++ })
        p.replay(manuscript, completedCount = 0)
        assertTrue(commands.isEmpty())
        p.replay(manuscript, completedCount = 1)
        val first = commands.single().second
        p.callback(first, done = true)
        val stale = commands.last().second
        p.pause()
        assertEquals(1, stopped)
        assertEquals(1, reread)
        p.callback(stale, done = true)
        assertEquals(2, commands.size)
        p.replay(manuscript, completedCount = 1)
        repeat(manuscript.sections.size) { p.callback(commands.last().second, done = true) }
        assertEquals(manuscript.sections, commands.takeLast(manuscript.sections.size).map { it.first })
        assertEquals(2, reread)
    }
}
