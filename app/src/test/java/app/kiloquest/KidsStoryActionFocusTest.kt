package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import app.kiloquest.game.AgeBand
import app.kiloquest.ui.KiloQuestTheme
import app.kiloquest.ui.kids.KidsMore
import app.kiloquest.ui.kids.rememberKidsStyle
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class KidsStoryActionFocusTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(qualifiers = "de-rDE-w480dp-h300dp-land-notnight-mdpi")
    fun startAndPauseKeepThePrimaryActionFocusedInShortLandscape() =
        verifyFocusTransition(SeriesPlaybackUi.READY, R.string.series_start)

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h480dp-port-notnight-mdpi")
    fun continueAndPauseKeepThePrimaryActionFocusedInNarrowPortrait() =
        verifyFocusTransition(SeriesPlaybackUi.RESUME, R.string.series_resume)

    @OptIn(ExperimentalComposeUiApi::class)
    private fun verifyFocusTransition(initial: SeriesPlaybackUi, start: Int) {
        val state = mutableStateOf(UiState(ageBand = AgeBand.MINI, seriesPlaybackUi = initial))
        val playbackCalls = mutableListOf<String>()
        val actions = object : KidsActions {
            override fun answerQuest(choice: Int?) = Unit
            override fun skipQuest() = Unit
            override fun dismissFeedback() = Unit
            override fun showKids(show: Boolean) = Unit
            override fun requestToilet() = Unit
            override fun setAvatar(emoji: String) = Unit
            override fun setRealMap(on: Boolean) = Unit
            override fun continueSeries(fromBeginning: Boolean) {
                playbackCalls += "play $fromBeginning"
                state.value = state.value.copy(seriesPlaybackUi = SeriesPlaybackUi.PLAYING)
            }
            override fun pauseSeries() {
                playbackCalls += "pause"
                state.value = state.value.copy(seriesPlaybackUi = SeriesPlaybackUi.RESUME)
            }
        }
        val keyboardInput = object : InputModeManager {
            override val inputMode = InputMode.Keyboard
            override fun requestInputMode(inputMode: InputMode) = inputMode == InputMode.Keyboard
        }
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        rule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f),
                LocalInputModeManager provides keyboardInput,
            ) {
                KiloQuestTheme(dark = false) {
                    KidsMore(state.value, actions, rememberKidsStyle(AgeBand.MINI), {}, {}, {})
                }
            }
        }

        rule.mainClock.advanceTimeBy(750)
        rule.runOnIdle { ShadowSystemClock.advanceBy(Duration.ofSeconds(1)) }
        Thread.sleep(450) // The existing menu tile debounces monotonic wall-time.
        text(R.string.kids_tile_series).performScrollTo().performClick()
        rule.runOnIdle { assertEquals(emptyList<String>(), playbackCalls) }

        text(start).performScrollTo().assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue("Virtual keyboard must first acquire focus", it()) }
            .assertIsFocused().performClick()
        text(R.string.series_pause).assertIsDisplayed().assertIsFocused().performClick()
        text(R.string.series_resume).assertIsDisplayed().assertIsFocused()
        text(R.string.series_restart).performScrollTo().assertIsDisplayed()
        rule.runOnIdle { assertEquals(listOf("play false", "pause"), playbackCalls) }
    }

    private fun text(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
}
