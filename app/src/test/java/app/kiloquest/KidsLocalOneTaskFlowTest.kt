package app.kiloquest

import android.app.Application
import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kiloquest.game.AgeBand
import app.kiloquest.ui.KiloQuestTheme
import java.util.Locale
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
import org.robolectric.shadows.ShadowTextToSpeech
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class KidsLocalOneTaskFlowTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val current = mutableStateOf(UiState(ageBand = AgeBand.PRO, realMap = false, localDevice = true))
    private val mounted = mutableStateOf(true)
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

    private fun text(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
    private fun desc(id: Int) = rule.onNodeWithContentDescription(rule.activity.getString(id))

    @After fun reset() {
        AppNetwork.configure { false }
        ShadowTextToSpeech.reset()
    }

    private fun show(band: AgeBand, saved: Boolean) {
        AppNetwork.configure { false }
        ShadowTextToSpeech.reset()
        ShadowTextToSpeech.addVoice(Voice("one-task-test-offline", Locale.getDefault(), Voice.QUALITY_NORMAL, Voice.LATENCY_NORMAL, false, emptySet()))
        rule.activity.getSharedPreferences("kq_kids_view", Context.MODE_PRIVATE).edit().putBoolean("one_task", saved).commit()
        current.value = current.value.copy(ageBand = band, points = 130, questsDone = 2)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                if (mounted.value) KiloQuestTheme(dark = false) { KidsScreen(current.value, actions) }
            }
        }
    }

    private fun stockTapReady() {
        rule.mainClock.advanceTimeBy(750)
        rule.runOnIdle { ShadowSystemClock.advanceBy(Duration.ofMillis(1000)) }
        Thread.sleep(450) // stock debounce also uses the host-visible wall clock under Robolectric
    }

    private fun openLookout(stockHome: Boolean = true) {
        val more = text(R.string.kids_bar_more).assertIsDisplayed()
        if (stockHome) stockTapReady()
        more.performClick()
        val games = text(R.string.kids_tile_games).performScrollTo()
        stockTapReady()
        games.performClick()
        text(R.string.kids_games_title).assertIsDisplayed()
        text(R.string.lookout_title).performScrollTo().performClick()
    }

    @Test
    @Config(qualifiers="de-w320dp-h480dp-port-notnight-mdpi")
    fun anExplicitLookoutTaskBecomesTheOnlyCardAndSurvivesPauseAndSwitching() {
        show(AgeBand.MINI, saved = false)
        openLookout()
        text(R.string.kids_one_task_this).assertDoesNotExist()
        text(R.string.lookout_red_things).performScrollTo().performClick()
        text(R.string.kids_one_task_this).performScrollTo().assertHasClickAction().performClick()
        val prompt = text(R.string.lookout_red_things)
        prompt.performScrollTo().assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        text(R.string.lookout_draw).assertDoesNotExist()
        desc(R.string.lookout_skip).assertIsDisplayed().assertHasClickAction().assertHeightIsAtLeast(72.dp)
        desc(R.string.lookout_pause).assertIsDisplayed().assertHasClickAction().assertHeightIsAtLeast(72.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        text(R.string.kids_bar_more).assertIsDisplayed().assertHeightIsAtLeast(72.dp)
        val speech = shadowOf(requireNotNull(ShadowTextToSpeech.getLastTextToSpeechInstance()))
        rule.runOnIdle {
            speech.onInitListener.onInit(TextToSpeech.SUCCESS)
            assertTrue(speech.spokenTextList.isEmpty())
        }
        text(R.string.lookout_read).performScrollTo().performClick()
        rule.runOnIdle { assertEquals(listOf(rule.activity.getString(R.string.lookout_red_things)), speech.spokenTextList) }
        desc(R.string.lookout_pause).performClick()
        prompt.assertDoesNotExist()
        rule.runOnIdle { assertTrue(speech.isStopped && speech.isShutdown) }
        text(R.string.kids_bar_more).performClick()
        desc(R.string.kids_tile_back).performClick()
        prompt.assertDoesNotExist()
        text(R.string.lookout_resume).assertIsDisplayed().performClick()
        prompt.performScrollTo().assertIsDisplayed()
        text(R.string.kids_bar_more).performClick()
        text(R.string.kids_one_task_off).performScrollTo().performClick()
        text(R.string.kids_home_mission_waiting).performScrollTo().assertIsDisplayed()
        stockTapReady()
        text(R.string.kids_bar_more).performClick()
        text(R.string.kids_one_task_on).performScrollTo().performClick()
        prompt.performScrollTo().assertIsDisplayed()
        desc(R.string.lookout_skip).performClick()
        text(R.string.kids_one_task_empty).performScrollTo().assertIsDisplayed()
        prompt.assertDoesNotExist()
        openLookout(stockHome = false)
        text(R.string.lookout_read).assertDoesNotExist()
        text(R.string.lookout_red_things).performScrollTo().assertIsDisplayed()
        rule.runOnIdle {
            assertNull(current.value.quest)
            assertEquals(130, current.value.points)
            assertEquals(2, current.value.questsDone)
            assertEquals(0, navCalls)
        }
    }

    @Test
    @Config(qualifiers="en-w480dp-h300dp-land-notnight-mdpi")
    fun savedOptInDoesNotPickATaskAndExistingRemoteAndNavigationDoNotUseIt() {
        show(AgeBand.PRO, saved = true)
        text(R.string.kids_one_task_empty).performScrollTo().assertIsDisplayed()
        text(R.string.lookout_read).assertDoesNotExist()
        text(R.string.kids_one_task_skip_short).assertDoesNotExist()
        assertNull(ShadowTextToSpeech.getLastTextToSpeechInstance())
        openLookout(stockHome = false)
        text(R.string.lookout_choose_scene).performScrollTo().performClick()
        text(R.string.lookout_mountains).performScrollTo().performClick()
        text(R.string.lookout_height_or_distance).performScrollTo().performClick()
        text(R.string.kids_one_task_this).performScrollTo().performClick()
        text(R.string.lookout_height_or_distance).performScrollTo().assertIsDisplayed()
        text(R.string.lookout_read).performScrollTo().assertHasClickAction()
        text(R.string.kids_one_task_skip_short).assertIsDisplayed().assertHeightIsAtLeast(56.dp)
        desc(R.string.lookout_pause).assertIsDisplayed().assertHeightIsAtLeast(56.dp)
        text(R.string.kids_bar_more).assertIsDisplayed().assertHeightIsAtLeast(56.dp)
        rule.runOnIdle { current.value = current.value.copy(navigating = true) }
        text(R.string.lookout_height_or_distance).assertDoesNotExist()
        text(R.string.kids_one_task_empty).assertDoesNotExist()
        desc(R.string.lookout_pause).assertDoesNotExist()
        rule.runOnIdle { current.value = current.value.copy(navigating = false, remote = true) }
        text(R.string.lookout_height_or_distance).assertDoesNotExist()
        openLookout(stockHome = true)
        text(R.string.lookout_red_things).performScrollTo().performClick()
        text(R.string.kids_one_task_this).assertDoesNotExist()
        // Restart without saved UI process state: preference survives, but no prompt is silently chosen.
        rule.runOnIdle { mounted.value = false; current.value = current.value.copy(remote = false) }
        rule.waitForIdle()
        rule.runOnIdle { mounted.value = true }
        text(R.string.kids_one_task_empty).performScrollTo().assertIsDisplayed()
        assertEquals(0, navCalls)
    }
}
