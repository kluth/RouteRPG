package app.kiloquest

import android.app.Application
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
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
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
        // This card deliberately ignores taps during its 400 ms debounce window.
        rule.runOnIdle { ShadowSystemClock.advanceBy(Duration.ofMillis(401)) }
        rule.onNodeWithContentDescription(readAloud)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performClick()
        rule.runOnIdle { assertEquals(listOf(fallback), spoken) }
    }
}
