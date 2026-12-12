package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowTextToSpeech

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "de-w320dp-h480dp-port-notnight-mdpi")
class KidsLookoutAccessibilityTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() {
        ShadowTextToSpeech.reset()
        AppNetwork.configure { false }
    }

    @Test fun sceneryChoiceHasExclusiveRoleAndContextOnExistingPickerWithoutAnyVoice() {
        var routeActions = 0
        val actions = object : KidsActions {
            override fun answerQuest(choice: Int?) { routeActions++ }
            override fun skipQuest() { routeActions++ }
            override fun dismissFeedback() { routeActions++ }
            override fun showKids(show: Boolean) { routeActions++ }
            override fun requestToilet() { routeActions++ }
            override fun setAvatar(emoji: String) { routeActions++ }
            override fun setRealMap(on: Boolean) { routeActions++ }
            override fun speakAloud(text: String): Boolean { routeActions++; return false }
        }
        val state = mutableStateOf(UiState(ageBand = AgeBand.MINI, localDevice = true, realMap = false))
        AppNetwork.configure { error("No network needed for scenery choice") }
        ShadowTextToSpeech.reset()
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                KiloQuestTheme(dark = false) {
                    KidsMore(state.value, actions, rememberKidsStyle(AgeBand.MINI),
                        onClose = {}, onOpenMap = {}, onPickAvatar = {}, directGames = true)
                }
            }
        }
        fun node(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
        fun tap(id: Int) = node(id).performScrollTo().performClick()
        fun status(id: Int) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,
            rule.activity.getString(R.string.lookout_current_scene, rule.activity.getString(id)))
        val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        tap(R.string.lookout_title)
        node(R.string.lookout_choose_scene).assert(status(R.string.lookout_anywhere)).assertHasClickAction()
        tap(R.string.lookout_choose_scene)
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)).assertCountEquals(1)
        rule.onAllNodes(radio).assertCountEquals(6)
        node(R.string.lookout_anywhere).assert(radio).assertIsSelected()
        node(R.string.lookout_mountains).assert(radio).assertIsNotSelected()

        tap(R.string.lookout_mountains)
        node(R.string.lookout_turtle_mountain).assertHasClickAction()
        node(R.string.lookout_choose_scene).assert(status(R.string.lookout_mountains))
        node(R.string.lookout_read).assertDoesNotExist()
        node(R.string.lookout_pause).performClick()
        node(R.string.lookout_choose_scene).assertDoesNotExist()
        node(R.string.lookout_resume).performClick()
        node(R.string.lookout_choose_scene).assert(status(R.string.lookout_mountains))
        tap(R.string.lookout_choose_scene)
        node(R.string.lookout_mountains).assert(radio).assertIsSelected()
        node(R.string.lookout_anywhere).assert(radio).assertIsNotSelected()
        assertNull(ShadowTextToSpeech.getLastTextToSpeechInstance())
        assertEquals(0, routeActions)
    }
}
