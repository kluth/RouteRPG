package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kiloquest.game.AgeBand
import app.kiloquest.ui.KiloQuestTheme
import app.kiloquest.ui.kids.KidsMore
import app.kiloquest.ui.kids.rememberKidsStyle
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowTextToSpeech

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class KidsLookoutLayoutTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private fun text(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
    private var navCalls = 0

    private val actions = object : KidsActions {
        override fun answerQuest(choice: Int?) { navCalls++ }
        override fun skipQuest() { navCalls++ }
        override fun dismissFeedback() { navCalls++ }
        override fun showKids(show: Boolean) { navCalls++ }
        override fun requestToilet() { navCalls++ }
        override fun setAvatar(emoji: String) { navCalls++ }
        override fun setRealMap(on: Boolean) { navCalls++ }
        override fun speakAloud(text: String): Boolean { navCalls++; return false }
    }

    @After fun reset() {
        AppNetwork.configure { false }
        ShadowTextToSpeech.reset()
    }

    private fun launch(band: AgeBand) {
        AppNetwork.configure { false }
        ShadowTextToSpeech.reset()
        val state = mutableStateOf(UiState(ageBand = band, localDevice = true, realMap = false))
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                KiloQuestTheme(dark = false) {
                    KidsMore(state.value, actions, rememberKidsStyle(band),
                        onClose = { navCalls++ }, onOpenMap = { navCalls++ }, onPickAvatar = { navCalls++ }, directGames = true)
                }
            }
        }
        text(R.string.kids_games_title).assertIsDisplayed()
        text(R.string.lookout_title).performScrollTo().performClick()
        text(R.string.lookout_title).assertIsDisplayed().assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }

    private fun SemanticsNodeInteraction.bottomAction(minHeight: Int) = assertIsDisplayed()
        .assertHasClickAction().assertHeightIsAtLeast(minHeight.dp)
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))

    @Test
    @Config(qualifiers="de-w320dp-h480dp-port-notnight-mdpi")
    fun germanMiniCanPauseEitherEndOfSixSceneChoicesAtDoubleFontScale() {
        launch(AgeBand.MINI)
        assertEquals("Bildschirm-Pause", rule.activity.getString(R.string.lookout_pause))
        assertEquals("Weiter", rule.activity.getString(R.string.lookout_resume))
        text(R.string.lookout_choose_scene).performScrollTo().performClick()
        text(R.string.lookout_anywhere).performScrollTo()
        val pause = text(R.string.lookout_pause).bottomAction(96)
        val top = pause.fetchSemanticsNode().boundsInRoot.top
        text(R.string.lookout_mountains).performScrollTo().assertIsDisplayed()
        assertEquals(top, pause.bottomAction(96).fetchSemanticsNode().boundsInRoot.top)
        pause.performTouchInput { click(center) }
        text(R.string.lookout_mountains).assertDoesNotExist()
        text(R.string.lookout_read).assertDoesNotExist()
        text(R.string.lookout_resume).bottomAction(96).performTouchInput { click(center) }
        text(R.string.lookout_mountains).performScrollTo().assertIsDisplayed()
        assertEquals(top, text(R.string.lookout_pause).bottomAction(96).fetchSemanticsNode().boundsInRoot.top)
        assertEquals(0, navCalls)
        assertNull(ShadowTextToSpeech.getLastTextToSpeechInstance())
    }

    @Test
    @Config(qualifiers="en-w480dp-h300dp-land-notnight-mdpi")
    fun englishProShortLandscapeKeepsPromptAndActionsReachable() {
        launch(AgeBand.PRO)
        assertEquals("Screen break", rule.activity.getString(R.string.lookout_pause))
        assertEquals("Continue", rule.activity.getString(R.string.lookout_resume))
        text(R.string.lookout_choose_scene).performScrollTo().performClick()
        text(R.string.lookout_anywhere).performScrollTo()
        val pause = text(R.string.lookout_pause).bottomAction(56)
        val top = pause.fetchSemanticsNode().boundsInRoot.top
        text(R.string.lookout_mountains).performScrollTo().performClick()
        text(R.string.lookout_height_or_distance).performScrollTo().performClick()
        val prompt = text(R.string.lookout_height_or_distance)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        prompt.performScrollTo().assertIsDisplayed()
        text(R.string.lookout_read).performScrollTo().assertHasClickAction()
        text(R.string.lookout_skip).performScrollTo().assertHasClickAction()
        assertEquals(top, pause.bottomAction(56).fetchSemanticsNode().boundsInRoot.top)
        rule.runOnIdle {
            assertTrue(shadowOf(requireNotNull(ShadowTextToSpeech.getLastTextToSpeechInstance())).spokenTextList.isEmpty())
        }
        pause.performTouchInput { click(center) }
        prompt.assertDoesNotExist()
        text(R.string.lookout_resume).bottomAction(56).performTouchInput { click(center) }
        prompt.performScrollTo().assertIsDisplayed()
        text(R.string.lookout_read).assertHasClickAction()
        assertEquals(0, navCalls)
    }
}
