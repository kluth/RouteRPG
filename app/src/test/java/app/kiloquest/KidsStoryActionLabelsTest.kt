package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import app.kiloquest.game.AgeBand
import app.kiloquest.ui.KiloQuestTheme
import app.kiloquest.ui.kids.KidsMore
import app.kiloquest.ui.kids.rememberKidsStyle
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class KidsStoryActionLabelsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(qualifiers = "de-w480dp-h300dp-land-notnight-mdpi")
    fun germanSmallLandscape() = verifyLabels("Geschichte abspielen", "Erneut abspielen")

    @Test
    @Config(qualifiers = "en-w320dp-h480dp-port-notnight-mdpi")
    fun englishNarrowPortrait() = verifyLabels("Play story", "Try playing again")

    private fun verifyLabels(play: String, retry: String) {
        val requested = mutableListOf<Boolean>()
        val state = mutableStateOf(UiState(ageBand = AgeBand.MINI, seriesPlaybackUi = SeriesPlaybackUi.READY))
        val actions = object : KidsActions {
            override fun answerQuest(choice: Int?) = Unit
            override fun skipQuest() = Unit
            override fun dismissFeedback() = Unit
            override fun showKids(show: Boolean) = Unit
            override fun requestToilet() = Unit
            override fun setAvatar(emoji: String) = Unit
            override fun setRealMap(on: Boolean) = Unit
            override fun continueSeries(fromBeginning: Boolean) {
                requested += fromBeginning
                state.value = state.value.copy(seriesPlaybackUi = SeriesPlaybackUi.VOICE_MISSING)
            }
        }
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                KiloQuestTheme(dark = false) {
                    KidsMore(state.value, actions, rememberKidsStyle(AgeBand.MINI), {}, {}, {})
                }
            }
        }
        val title = rule.activity.getString(R.string.kids_tile_series)
        val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        // The existing menu tile uses a real wall-clock tap debounce.
        Thread.sleep(450)
        rule.onNodeWithText(title).performScrollTo().performClick()
        rule.onNodeWithText(title).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
            .assertIsDisplayed().assertHasNoClickAction()
        rule.runOnIdle { assertTrue(requested.isEmpty()) }
        rule.onNodeWithText(play).assert(button).assertHasClickAction().performScrollTo().assertIsDisplayed().performClick()
        rule.onNodeWithText(play).assertDoesNotExist()
        rule.onNodeWithText(rule.activity.getString(R.string.series_local_voice_missing)).performScrollTo().assertIsDisplayed()
        rule.runOnIdle { assertEquals(listOf(false), requested) }
        rule.onNodeWithText(retry).assert(button).assertHasClickAction().performScrollTo().assertIsDisplayed().performClick()
        rule.runOnIdle { assertEquals(listOf(false, false), requested) }
    }
}
