package app.kiloquest

import java.security.MessageDigest
import java.text.BreakIterator
import java.util.Locale

enum class SeriesPlaybackUi { READY, RESUME, EDITED, PLAYING, VOICE_MISSING }

internal class BundledStory(val episode: Int, val locale: Locale, text: String) {
    private val normalized = text.trim()
    val sections: List<String> = run {
        val splitter = BreakIterator.getSentenceInstance(locale)
        splitter.setText(normalized)
        buildList {
            var start = splitter.first()
            var end = splitter.next()
            while (end != BreakIterator.DONE) {
                normalized.substring(start, end).trim().takeIf(String::isNotEmpty)?.let(::add)
                start = end
                end = splitter.next()
            }
        }
    }
    val key: String = MessageDigest.getInstance("SHA-256")
        .digest(("series-v1\n" + locale.toLanguageTag() + "\n" + sections.joinToString("\u0000")).toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}

/** Exactly one local cursor over bundled resources, never a listen-history or spoken text. */
internal data class BundledStoryCursor(val episode: Int, val key: String, val next: Int) {
    fun encode(): String = "$episode:$key:$next"
    companion object {
        private val shape = Regex("([1-6]):([a-f0-9]{64}):([0-9]{1,3})")
        fun decode(raw: String?): BundledStoryCursor? {
            val match = raw?.let(shape::matchEntire) ?: return null
            return BundledStoryCursor(match.groupValues[1].toInt(), match.groupValues[2], match.groupValues[3].toInt())
        }
    }
}

/** One sentence in flight. A stop, error, rejected utterance or stale callback cannot advance progress. */
internal class BundledStoryPlayback(
    private val read: () -> BundledStoryCursor?,
    private val save: (BundledStoryCursor?) -> Unit,
    private val play: (text: String, locale: Locale, id: String) -> Boolean,
    private val stopVoice: () -> Unit,
    private val onState: (SeriesPlaybackUi) -> Unit,
    private val onEpisodeDone: (Int) -> Unit,
    private val onReplayFinished: () -> Unit = {},
) {
    private data class Active(val story: BundledStory, val section: Int, val id: String, val replay: Boolean)
    private var active: Active? = null

    fun stateFor(story: BundledStory): SeriesPlaybackUi {
        val cursor = read() ?: return SeriesPlaybackUi.READY
        if (cursor.episode != story.episode) return SeriesPlaybackUi.READY
        if (cursor.key != story.key) return SeriesPlaybackUi.EDITED
        return if (cursor.next in 1 until story.sections.size) SeriesPlaybackUi.RESUME else SeriesPlaybackUi.READY
    }

    fun start(story: BundledStory, fromBeginning: Boolean) {
        if (active != null || story.sections.isEmpty()) return
        val available = stateFor(story)
        // If bundled content or locale changed, only the user's explicit "from beginning" can proceed.
        if (available == SeriesPlaybackUi.EDITED && !fromBeginning) return
        val section = if (!fromBeginning && available == SeriesPlaybackUi.RESUME) read()?.next ?: 0 else 0
        if (fromBeginning) save(null)
        queue(story, section)
    }

    fun replay(story: BundledStory, completedCount: Int) {
        if (active != null || story.sections.isEmpty() || story.episode !in 1..completedCount) return
        queue(story, 0, replay = true)
    }

    private fun queue(story: BundledStory, section: Int, replay: Boolean = false) {
        val token = Active(story, section, "kq-bundled-series-${java.util.UUID.randomUUID()}", replay)
        active = token
        if (play(story.sections[section], story.locale, token.id)) onState(SeriesPlaybackUi.PLAYING)
        else { active = null; onState(SeriesPlaybackUi.VOICE_MISSING) }
    }

    fun callback(id: String?, done: Boolean, failed: Boolean = false) {
        val current = active?.takeIf { it.id == id } ?: return
        active = null
        if (current.replay) {
            val next = current.section + 1
            if (done && next < current.story.sections.size) queue(current.story, next, replay = true)
            else if (failed) onState(SeriesPlaybackUi.VOICE_MISSING)
            else onReplayFinished()
            return
        }
        if (!done) {
            onState(if (failed) SeriesPlaybackUi.VOICE_MISSING else stateFor(current.story))
            return
        }
        val next = current.section + 1
        if (next < current.story.sections.size) {
            save(BundledStoryCursor(current.story.episode, current.story.key, next))
            queue(current.story, next)
        } else {
            save(null)
            onEpisodeDone(current.story.episode)
        }
    }

    fun pause() {
        val current = active ?: return
        active = null // Retire before stop; late completion cannot change the cursor.
        stopVoice()
        if (current.replay) onReplayFinished() else onState(stateFor(current.story))
    }
}
