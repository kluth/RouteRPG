package app.kiloquest

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.kiloquest.game.AgeBand
import app.kiloquest.game.Quest
import app.kiloquest.game.QuestType
import app.kiloquest.ui.KiloQuestTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
class KidsMissionHomeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val kidsActions = object : KidsActions {
        override fun answerQuest(choice: Int?) {}
        override fun skipQuest() {}
        override fun dismissFeedback() {}
        override fun showKids(show: Boolean) {}
        override fun requestToilet() {}
        override fun setAvatar(emoji: String) {}
        override fun setRealMap(on: Boolean) {}
    }

    private fun text(id: Int) = rule.onNodeWithText(rule.activity.getString(id))

    @Test
    fun idleGamesButtonOpensGamesDirectlyAndBackReturnsHome() {
        rule.setContent {
            KiloQuestTheme(dark = false) { KidsScreen(UiState(ageBand = AgeBand.MINI), kidsActions) }
        }
        text(R.string.kids_home_mission_waiting).assertIsDisplayed()
        text(R.string.kids_tile_games).performClick()
        text(R.string.kids_games_title).assertIsDisplayed()
        text(R.string.kids_memory_title).assertIsDisplayed()
        text(R.string.kids_more_title).assertDoesNotExist()
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.kids_tile_back)).performClick()
        text(R.string.kids_home_mission_waiting).assertIsDisplayed()
        // Returning home recreates the bottom bar's 400 ms wall-clock debouncer.
        rule.runOnIdle { ShadowSystemClock.advanceBy(Duration.ofMillis(500)) }
        text(R.string.kids_bar_more).performClick()
        text(R.string.kids_more_title).assertIsDisplayed()
    }

    @Test
    fun activeMissionAndResultHaveDistinctHeadersAndCalmModeSuppressesMission() {
        val quest = Quest("windmill", "quest_windmill", QuestType.SPOTTING, 0.0)
        val current = mutableStateOf(UiState(quest = quest, ageBand = AgeBand.MINI))
        rule.setContent {
            KiloQuestTheme(dark = false) { KidsScreen(current.value, kidsActions) }
        }
        text(R.string.kids_home_mission_current).assertIsDisplayed()
        text(R.string.kids_home_mission_waiting).assertDoesNotExist()

        rule.runOnIdle { current.value = current.value.copy(quest = null, feedback = QuestFeedback(true, 10, null)) }
        text(R.string.kids_home_mission_result).assertIsDisplayed()
        text(R.string.kids_home_mission_current).assertDoesNotExist()

        rule.runOnIdle { current.value = current.value.copy(quest = quest, feedback = null, navigating = true, curvy = true) }
        text(R.string.kids_home_mission_current).assertDoesNotExist()
        text(R.string.kids_home_mission_result).assertDoesNotExist()
        text(R.string.kids_bar_toilet).assertIsDisplayed()
    }
}
