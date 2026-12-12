package app.kiloquest

import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.kiloquest.game.AgeBand
import app.kiloquest.ui.KiloQuestTheme
import app.kiloquest.ui.kids.KidsMore
import app.kiloquest.ui.kids.rememberKidsStyle
import java.time.Duration
import java.util.Locale
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.shadows.ShadowTextToSpeech

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
class KidsLookoutFlowTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private fun text(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
    private fun nextTapReady() {
        rule.mainClock.advanceTimeBy(750)
        rule.runOnIdle { ShadowSystemClock.advanceBy(Duration.ofMillis(1000)) }
    }

    private class Actions : KidsActions {
        var calls = 0
        override fun answerQuest(choice: Int?) { calls++ }
        override fun skipQuest() { calls++ }
        override fun dismissFeedback() { calls++ }
        override fun showKids(show: Boolean) { calls++ }
        override fun requestToilet() { calls++ }
        override fun setAvatar(emoji: String) { calls++ }
        override fun setRealMap(on: Boolean) { calls++ }
        override fun speakAloud(text: String): Boolean { calls++; return false }
        override fun speakAloudExplicitly(text: String): Boolean { calls++; return false }
    }

    @After fun reset() {
        AppNetwork.configure { false }
        ShadowTextToSpeech.reset()
    }

    private fun openLookout(actions: Actions, state: androidx.compose.runtime.MutableState<UiState>, fromMore: Boolean = true) {
        AppNetwork.configure { false }
        ShadowTextToSpeech.reset()
        ShadowTextToSpeech.addVoice(Voice("lookout-test-offline", Locale.getDefault(), Voice.QUALITY_NORMAL, Voice.LATENCY_NORMAL, false, emptySet()))
        rule.setContent {
            KiloQuestTheme(dark = false) {
                if (fromMore) {
                    KidsMore(state.value, actions, rememberKidsStyle(state.value.ageBand), onClose = {}, onOpenMap = {}, onPickAvatar = {})
                } else {
                    KidsScreen(state.value, actions)
                }
            }
        }
        nextTapReady()
        // The general game tile uses the existing 400ms wall-clock debounce.
        if (fromMore) {
            text(R.string.kids_more_title).assertIsDisplayed()
            Thread.sleep(450)
            text(R.string.kids_tile_games).performScrollTo().performClick()
        } else {
            text(R.string.kids_tile_games).performClick()
        }
        text(R.string.kids_games_title).assertIsDisplayed()
        text(R.string.lookout_title).performScrollTo().performClick()
    }

    @Test fun standaloneOfflineChoiceReadsOnlyOnDemandAndRetainsSelectionDuringPauseAndCurve() {
        val actions = Actions()
        val state = mutableStateOf(UiState(ageBand = AgeBand.MINI, localDevice = true, realMap = false, points = 17))
        openLookout(actions, state, fromMore = false)
        text(R.string.lookout_red_things).assertIsDisplayed()
        text(R.string.lookout_draw).assertIsDisplayed()
        text(R.string.lookout_read).assertDoesNotExist()
        text(R.string.lookout_red_things).performClick()
        text(R.string.lookout_read).assertIsDisplayed()
        val firstEngine = requireNotNull(ShadowTextToSpeech.getLastTextToSpeechInstance())
        val first = shadowOf(firstEngine)
        val question = rule.activity.getString(R.string.lookout_red_things)
        rule.runOnIdle {
            assertFalse(first.isShutdown)
            first.onInitListener.onInit(TextToSpeech.SUCCESS)
            assertTrue(first.spokenTextList.isEmpty())
            assertNotNull(selectLocalVoice(firstEngine.voices, Locale.getDefault()))
        }
        text(R.string.lookout_read).performClick()
        rule.runOnIdle { assertEquals(listOf(question), first.spokenTextList) }

        text(R.string.lookout_pause).assertIsDisplayed().performClick()
        rule.runOnIdle { assertTrue(first.isStopped && first.isShutdown) }
        text(R.string.lookout_red_things).assertDoesNotExist()
        text(R.string.lookout_read).assertDoesNotExist()
        text(R.string.lookout_resume).performClick()
        text(R.string.lookout_red_things).assertIsDisplayed()
        val resumed = shadowOf(requireNotNull(ShadowTextToSpeech.getLastTextToSpeechInstance()))
        rule.runOnIdle { assertTrue(resumed.spokenTextList.isEmpty()) }

        rule.runOnIdle { state.value = state.value.copy(navigating = true, curvy = true) }
        text(R.string.sickness_look_out).assertIsDisplayed()
        rule.runOnIdle { assertTrue(resumed.isStopped && resumed.isShutdown) }
        text(R.string.lookout_red_things).assertDoesNotExist()
        text(R.string.lookout_read).assertDoesNotExist()
        rule.runOnIdle { state.value = state.value.copy(curvy = false) }
        text(R.string.lookout_red_things).assertIsDisplayed()
        val afterCurve = shadowOf(requireNotNull(ShadowTextToSpeech.getLastTextToSpeechInstance()))
        rule.runOnIdle {
            assertTrue(afterCurve.spokenTextList.isEmpty())
            assertEquals(17, state.value.points)
            assertEquals(0, actions.calls)
        }
        text(R.string.lookout_skip).performScrollTo().performClick()
        text(R.string.lookout_red_things).assertExists()
        text(R.string.lookout_draw).assertExists()
        text(R.string.lookout_read).assertDoesNotExist()
        assertEquals(0, actions.calls)
    }

    @Test fun manuallyChosenMountainsUseAgeBandWithNoLocationOrQuestPipeline() {
        val actions = Actions()
        val state = mutableStateOf(UiState(ageBand = AgeBand.PRO, localDevice = true, realMap = false))
        openLookout(actions, state)
        text(R.string.lookout_choose_scene).performScrollTo().performClick()
        text(R.string.lookout_mountains).performScrollTo().performClick()
        text(R.string.lookout_height_or_distance).assertExists()
        text(R.string.lookout_draw).assertExists()
        text(R.string.lookout_red_things).assertDoesNotExist()
        assertNull(state.value.position)
        assertNull(state.value.quest)
        assertEquals(0, actions.calls)
    }
}
