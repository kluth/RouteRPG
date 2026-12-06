package app.kiloquest

import android.app.Application
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.kiloquest.game.AgeBand
import app.kiloquest.game.QuestKind
import app.kiloquest.game.QuestType
import app.kiloquest.game.WikiStories
import app.kiloquest.link.QuestDto
import app.kiloquest.link.Snapshot
import app.kiloquest.link.toUiState
import app.kiloquest.ui.KiloQuestTheme
import app.kiloquest.ui.kids.Debouncer
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
class KidsLocalWikiReadoutTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun legacyHostStoryDisplaysAndReadsOnlyTheLocalWindowTask() {
        val rawTitle = "QA_LEGACY_ARTICLE_TITLE"
        val rawExtract = "QA_LEGACY_ARTICLE_EXTRACT"
        val rawOption = "QA_LEGACY_ARTICLE_OPTION"
        val raw = QuestDto(
            "story_2", WikiStories.TEXT_KEY, QuestType.STORY.name, QuestKind.CHOICE.name,
            listOf(rawOption), listOf(rawTitle, rawExtract), 17, 3600.0,
        )
        // EXPLORER does not auto-read on arrival, so this tests the accessible explicit action.
        val state = Snapshot(seq = 1, quest = raw).toUiState(AgeBand.EXPLORER)
        val spoken = mutableListOf<String>()
        val actions = object : KidsActions {
            override fun answerQuest(choice: Int?) {}
            override fun skipQuest() {}
            override fun dismissFeedback() {}
            override fun showKids(show: Boolean) {}
            override fun requestToilet() {}
            override fun setAvatar(emoji: String) {}
            override fun setRealMap(on: Boolean) {}
            override fun speakAloud(text: String): Boolean {
                spoken += text
                return true
            }
        }
        val fallback = rule.activity.getString(R.string.fact_fallback)
        val readAloud = rule.activity.getString(R.string.mini_read_aloud)
        rule.setContent { KiloQuestTheme(dark = false) { KidsScreen(state, actions) } }

        rule.onNodeWithText(fallback).assertExists()
        for (rawText in listOf(rawTitle, rawExtract, rawOption)) {
            rule.onNodeWithText(rawText, substring = true).assertDoesNotExist()
        }
        val readButton = rule.onNodeWithContentDescription(readAloud)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        val debounceProbe = rule.runOnIdle {
            assertEquals(emptyList<String>(), spoken)
            // Constructed after the visible card, this probe uses the very same clock and gap.
            Debouncer()
        }
        // Advance the paused Android clock. If the JVM wall clock drives the product here,
        // wait only until the same debounce implementation confirms that its gap has elapsed.
        rule.runOnIdle { SystemClock.sleep(500) }
        rule.waitUntil(timeoutMillis = 3_000) {
            rule.runOnUiThread {
                var ready = false
                debounceProbe.run { ready = true }
                ready
            }
        }
        readButton.performClick()
        rule.runOnIdle { assertEquals(listOf(fallback), spoken) }
    }
}
