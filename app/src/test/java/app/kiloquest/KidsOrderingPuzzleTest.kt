package app.kiloquest

import android.app.Application
import android.net.ConnectivityManager
import android.provider.Settings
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
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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
@Config(sdk = [34], application = Application::class)
class KidsOrderingPuzzleTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() {
        AppNetwork.configure { false }
        ShadowTextToSpeech.reset()
    }
    private var navCalls = 0

    private fun text(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
    private fun tap(id: Int) = text(id).performScrollTo().performClick()
    private fun footer(id: Int) = text(id).assertIsDisplayed().assertHeightIsAtLeast(56.dp)
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))

    private fun launch(band: AgeBand, voice: Voice): androidx.compose.runtime.MutableState<UiState> {
        ShadowTextToSpeech.reset()
        ShadowTextToSpeech.addVoice(voice)
        AppNetwork.configure { error("Offline game must not read network consent") }
        rule.runOnUiThread {
            Settings.Global.putInt(rule.activity.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 1)
            shadowOf(rule.activity.getSystemService(ConnectivityManager::class.java)).setActiveNetworkInfo(null)
        }
        val state = mutableStateOf(UiState(ageBand = band, localDevice = true, realMap = false, points = 11))
        val actions = object : KidsActions {
            override fun answerQuest(choice: Int?) { navCalls++ }
            override fun skipQuest() { navCalls++ }
            override fun dismissFeedback() { navCalls++ }
            override fun showKids(show: Boolean) { navCalls++ }
            override fun requestToilet() { navCalls++ }
            override fun setAvatar(emoji: String) { navCalls++ }
            override fun setRealMap(on: Boolean) { navCalls++ }
            override fun speakAloud(text: String): Boolean { navCalls++; return false }
            override fun speakAloudExplicitly(text: String): Boolean { navCalls++; return false }
        }
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                KiloQuestTheme(dark = false) {
                    KidsMore(state.value, actions, rememberKidsStyle(band),
                        onClose = { navCalls++ }, onOpenMap = { navCalls++ }, onPickAvatar = { navCalls++ })
                }
            }
        }
        text(R.string.kids_more_title).assertExists()
        rule.mainClock.advanceTimeBy(750)
        rule.runOnIdle { ShadowSystemClock.advanceBy(Duration.ofMillis(1000)) }
        Thread.sleep(450) // Existing main Games tile wall-clock debounce.
        tap(R.string.kids_tile_games)
        text(R.string.kids_games_title).assertExists()
        tap(R.string.kids_order_title)
        text(R.string.kids_order_start).assertExists()
        text(R.string.kids_order_read).assertDoesNotExist()
        assertNull(ShadowTextToSpeech.getLastTextToSpeechInstance())
        return state
    }

    @Test @Config(qualifiers = "de-rDE-w320dp-h480dp-port-notnight-mdpi")
    fun germanPlayUsesOnlyOralCluesAndKeepsHintThroughScreenBreak() {
        val state = launch(AgeBand.MINI,
            Voice("local-de", Locale.GERMANY, Voice.QUALITY_NORMAL, Voice.LATENCY_NORMAL, false, emptySet()))
        tap(R.string.kids_order_start)
        text(R.string.kids_order_question).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        rule.onNodeWithText("Fuchs kommt vor Igel.").assertExists()
        rule.onNodeWithText("Hase steht ganz hinten.").assertExists()
        rule.onNodeWithText("In der Mitte steht: Igel.").assertDoesNotExist()
        val pauseTop = footer(R.string.lookout_pause).fetchSemanticsNode().boundsInRoot.top
        val engine = shadowOf(requireNotNull(ShadowTextToSpeech.getLastTextToSpeechInstance()))
        rule.runOnIdle { engine.onInitListener.onInit(TextToSpeech.SUCCESS) }
        tap(R.string.kids_order_hint)
        text(R.string.kids_order_hint_back).assertExists()
        rule.runOnIdle { assertTrue(engine.spokenTextList.isEmpty()) }
        tap(R.string.kids_order_read)
        rule.runOnIdle {
            assertEquals(listOf("Fuchs kommt vor Igel. Hase steht ganz hinten. Wer steht in der Mitte?"), engine.spokenTextList)
        }
        assertEquals(pauseTop, footer(R.string.lookout_pause).fetchSemanticsNode().boundsInRoot.top)
        footer(R.string.lookout_pause).performClick()
        text(R.string.kids_order_question).assertDoesNotExist()
        text(R.string.kids_order_hint_back).assertDoesNotExist()
        rule.runOnIdle { assertTrue(engine.isStopped && engine.isShutdown) }
        footer(R.string.lookout_resume).performClick()
        text(R.string.kids_order_question).assertExists()
        text(R.string.kids_order_hint_back).assertExists()
        val resumed = shadowOf(requireNotNull(ShadowTextToSpeech.getLastTextToSpeechInstance()))
        rule.runOnIdle { assertTrue(resumed.spokenTextList.isEmpty()) }
        tap(R.string.kids_order_reveal)
        rule.onNodeWithText("In der Mitte steht: Igel.").assertExists()
        tap(R.string.kids_order_next)
        rule.onNodeWithText("Bär steht ganz vorne.").assertExists()
        text(R.string.kids_order_hint_back).assertDoesNotExist()
        rule.onNodeWithText("In der Mitte steht: Igel.").assertDoesNotExist()
        tap(R.string.lookout_skip)
        rule.onNodeWithText("Hase kommt vor Frosch.").assertExists()
        tap(R.string.lookout_skip)
        text(R.string.kids_order_end).assertExists()
        assertEquals(11, state.value.points)
        assertEquals(0, navCalls)
    }

    @Test @Config(qualifiers = "en-rUS-w480dp-h300dp-land-notnight-mdpi")
    fun englishNetworkOnlyVoiceFallsBackToTextAndBackDiscardsThisSheet() {
        val state = launch(AgeBand.PRO,
            Voice("network-en", Locale.US, Voice.QUALITY_HIGH, Voice.LATENCY_NORMAL, true, emptySet()))
        tap(R.string.kids_order_start)
        text(R.string.kids_order_question).assertExists()
        val engine = shadowOf(requireNotNull(ShadowTextToSpeech.getLastTextToSpeechInstance()))
        rule.runOnIdle { engine.onInitListener.onInit(TextToSpeech.SUCCESS) }
        tap(R.string.kids_order_read)
        text(R.string.kids_order_read_unavailable).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Hare is at the back.").performScrollTo().assertIsDisplayed()
        assertTrue(engine.spokenTextList.isEmpty())
        tap(R.string.lookout_skip)
        rule.onNodeWithText("Bear is at the front.").assertExists()
        rule.runOnIdle { state.value = state.value.copy(navigating = true, curvy = true) }
        text(R.string.sickness_look_out).assertExists()
        text(R.string.kids_order_read).assertDoesNotExist()
        rule.runOnIdle { state.value = state.value.copy(curvy = false, navigating = false) }
        rule.onNodeWithText("Bear is at the front.").assertExists()
        footer(R.string.lookout_pause).assertIsDisplayed()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        text(R.string.kids_games_title).assertExists()
        tap(R.string.kids_order_title)
        text(R.string.kids_order_start).assertExists()
        text(R.string.kids_order_read).assertDoesNotExist()
        assertEquals(0, navCalls)
    }
}
