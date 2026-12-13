package app.kiloquest

import android.app.Application
import android.net.ConnectivityManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kiloquest.game.AgeBand
import app.kiloquest.ui.KiloQuestTheme
import app.kiloquest.ui.kids.KidsMore
import app.kiloquest.ui.kids.LookoutSelectionSymbol
import app.kiloquest.ui.kids.rememberKidsStyle
import java.time.Duration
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
@Config(sdk = [34], application = Application::class)
class KidsLookoutSymbolsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private fun text(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
    private fun icon(symbol: LookoutSelectionSymbol) = rule.onNodeWithTag(symbol.tag, useUnmergedTree = true)
    private var providerCalls = 0
    private var navCalls = 0

    @After fun reset() {
        AppNetwork.configure { false }
        ShadowTextToSpeech.reset()
    }

    private fun launch(band: AgeBand) {
        ShadowTextToSpeech.reset()
        AppNetwork.configure { providerCalls++; false }
        rule.runOnUiThread {
            Settings.Global.putInt(rule.activity.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 1)
            val manager = rule.activity.getSystemService(ConnectivityManager::class.java)
            shadowOf(manager).setActiveNetworkInfo(null)
        }
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                KiloQuestTheme(dark = false) {
                    KidsMore(UiState(ageBand = band, localDevice = true, realMap = false),
                        object : KidsActions {
                            override fun answerQuest(choice: Int?) { navCalls++ }
                            override fun skipQuest() { navCalls++ }
                            override fun dismissFeedback() { navCalls++ }
                            override fun showKids(show: Boolean) { navCalls++ }
                            override fun requestToilet() { navCalls++ }
                            override fun setAvatar(emoji: String) { navCalls++ }
                            override fun setRealMap(on: Boolean) { navCalls++ }
                            override fun speakAloud(text: String): Boolean { navCalls++; return false }
                        }, rememberKidsStyle(band),
                        onClose = { navCalls++ }, onOpenMap = { navCalls++ }, onPickAvatar = { navCalls++ })
                }
            }
        }
        rule.mainClock.advanceTimeBy(750)
        rule.runOnIdle { ShadowSystemClock.advanceBy(Duration.ofMillis(1000)) }
        Thread.sleep(450) // Existing main Games tile wall-clock debounce.
        text(R.string.kids_tile_games).performScrollTo().performClick()
        text(R.string.kids_games_title).assertExists()
        text(R.string.lookout_title).performScrollTo().performClick()
    }

    private fun card(scene: Int, question: Int, symbol: LookoutSelectionSymbol, absent: LookoutSelectionSymbol, band: AgeBand) {
        launch(band)
        text(R.string.lookout_red_things).assertExists()
        LookoutSelectionSymbol.entries.forEach { icon(it).assertDoesNotExist() }
        text(R.string.lookout_choose_scene).performScrollTo().performClick()
        text(scene).performScrollTo().performClick()
        val choice = text(question).performScrollTo().assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp).assertHasClickAction()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        rule.onAllNodesWithText(rule.activity.getString(question)).assertCountEquals(1)
        icon(symbol).performScrollTo().assertIsDisplayed()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
        val iconBounds = icon(symbol).fetchSemanticsNode().boundsInRoot
        val choiceBounds = choice.fetchSemanticsNode().boundsInRoot
        assertTrue(iconBounds.width >= 44f && iconBounds.height >= 44f)
        assertTrue(iconBounds.left >= choiceBounds.left && iconBounds.right <= choiceBounds.right)
        icon(absent).assertDoesNotExist()
        text(R.string.lookout_draw).assertExists()
        text(R.string.lookout_read).assertDoesNotExist()
        assertNull(ShadowTextToSpeech.getLastTextToSpeechInstance())

        icon(symbol).performTouchInput { click(center) }
        icon(symbol).assertDoesNotExist()
        val pause = text(R.string.lookout_pause).assertIsDisplayed()
        text(R.string.lookout_read).performScrollTo().assertHasClickAction()
        rule.runOnIdle {
            assertTrue(shadowOf(requireNotNull(ShadowTextToSpeech.getLastTextToSpeechInstance())).spokenTextList.isEmpty())
        }
        pause.performClick()
        text(question).assertDoesNotExist()
        text(R.string.lookout_resume).assertIsDisplayed().performClick()
        text(question).assertExists()
        text(R.string.lookout_read).performScrollTo().assertHasClickAction()
        text(R.string.lookout_skip).performScrollTo().performClick()
        text(question).performScrollTo().assertIsDisplayed()
        icon(symbol).performScrollTo().assertIsDisplayed()
        text(R.string.lookout_read).assertDoesNotExist()
        assertEquals(0, navCalls)
        assertEquals(0, providerCalls)
    }

    @Test @Config(qualifiers = "de-w320dp-h480dp-port-notnight-mdpi")
    fun germanTreeChoiceOfflineAtDoubleFont() =
        card(R.string.lookout_woods, R.string.lookout_odd_tree,
            LookoutSelectionSymbol.ODD_TREE, LookoutSelectionSymbol.SHUTTERS, AgeBand.MINI)

    @Test @Config(qualifiers = "en-w480dp-h300dp-land-notnight-mdpi")
    fun englishShutterChoiceOfflineAtDoubleFont() =
        card(R.string.lookout_city, R.string.lookout_shutters,
            LookoutSelectionSymbol.SHUTTERS, LookoutSelectionSymbol.ODD_TREE, AgeBand.PRO)
}
