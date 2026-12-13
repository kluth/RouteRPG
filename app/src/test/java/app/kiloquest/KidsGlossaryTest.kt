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
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kiloquest.game.AgeBand
import app.kiloquest.ui.KiloQuestTheme
import app.kiloquest.ui.kids.KidsMore
import app.kiloquest.ui.kids.glossaryMatches
import app.kiloquest.ui.kids.rememberKidsStyle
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
import org.robolectric.shadows.ShadowTextToSpeech

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class KidsGlossaryTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() {
        AppNetwork.configure { false }
        ShadowTextToSpeech.reset()
    }
    private var navCalls = 0

    private fun text(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
    private fun tap(id: Int) = text(id).performScrollTo().performClick()
    private fun search() = rule.onNodeWithContentDescription(rule.activity.getString(R.string.kids_glossary_search))
    private fun footer(id: Int) = text(id).assertIsDisplayed().assertHeightIsAtLeast(56.dp)
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))

    private fun launch(band: AgeBand, voice: Voice): androidx.compose.runtime.MutableState<UiState> {
        ShadowTextToSpeech.reset()
        ShadowTextToSpeech.addVoice(voice)
        AppNetwork.configure { error("Offline glossary must not read network consent") }
        rule.runOnUiThread {
            Settings.Global.putInt(rule.activity.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 1)
            shadowOf(rule.activity.getSystemService(ConnectivityManager::class.java)).setActiveNetworkInfo(null)
        }
        val state = mutableStateOf(UiState(ageBand = band, localDevice = true, realMap = false))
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
        tap(R.string.kids_glossary_title)
        text(R.string.kids_glossary_title).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        text(R.string.kids_glossary_read).assertDoesNotExist()
        assertNull(ShadowTextToSpeech.getLastTextToSpeechInstance())
        return state
    }

    @Test @Config(qualifiers = "de-rDE-w320dp-h480dp-port-notnight-mdpi")
    fun germanOfflineSearchReadsOnlyAfterTapAndKeepsTheSameTermThroughPauseAndCurve() {
        val state = launch(AgeBand.MINI,
            Voice("local-de", Locale.GERMANY, Voice.QUALITY_NORMAL, Voice.LATENCY_NORMAL, false, emptySet()))
        text(R.string.kids_glossary_wind).assertExists()
        text(R.string.kids_glossary_lock).assertExists()
        tap(R.string.kids_glossary_wind)
        text(R.string.kids_glossary_wind_text).performScrollTo().assertIsDisplayed()
        val windEngine = shadowOf(requireNotNull(ShadowTextToSpeech.getLastTextToSpeechInstance()))
        rule.runOnIdle { assertTrue(windEngine.spokenTextList.isEmpty()) }
        tap(R.string.kids_glossary_terms)
        rule.runOnIdle { assertTrue(windEngine.isStopped && windEngine.isShutdown) }
        val position = footer(R.string.lookout_pause).fetchSemanticsNode().boundsInRoot.top
        search().performScrollTo().performTextInput("gruEnbruecke")
        text(R.string.kids_glossary_wind).assertDoesNotExist()
        text(R.string.kids_glossary_lock).assertDoesNotExist()
        tap(R.string.kids_glossary_bridge)
        text(R.string.kids_glossary_bridge).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        val engine = shadowOf(requireNotNull(ShadowTextToSpeech.getLastTextToSpeechInstance()))
        rule.runOnIdle {
            engine.onInitListener.onInit(TextToSpeech.SUCCESS)
            assertTrue(engine.spokenTextList.isEmpty())
        }
        tap(R.string.kids_glossary_read)
        rule.runOnIdle {
            assertEquals(listOf(rule.activity.getString(R.string.kids_glossary_bridge) + ". " +
                rule.activity.getString(R.string.kids_glossary_bridge_text)), engine.spokenTextList)
        }
        assertEquals(position, footer(R.string.lookout_pause).fetchSemanticsNode().boundsInRoot.top)
        footer(R.string.lookout_pause).performClick()
        text(R.string.kids_glossary_bridge_text).assertDoesNotExist()
        text(R.string.kids_glossary_read).assertDoesNotExist()
        rule.runOnIdle { assertTrue(engine.isStopped && engine.isShutdown) }
        footer(R.string.lookout_resume).performClick()
        text(R.string.kids_glossary_bridge_text).assertExists()
        val resumed = shadowOf(requireNotNull(ShadowTextToSpeech.getLastTextToSpeechInstance()))
        rule.runOnIdle { assertTrue(resumed.spokenTextList.isEmpty()) }
        rule.runOnIdle { state.value = state.value.copy(navigating = true, curvy = true) }
        text(R.string.sickness_look_out).assertExists()
        text(R.string.kids_glossary_read).assertDoesNotExist()
        rule.runOnIdle { assertTrue(resumed.isStopped && resumed.isShutdown) }
        rule.runOnIdle { state.value = state.value.copy(curvy = false) }
        text(R.string.kids_glossary_bridge_text).assertExists()
        tap(R.string.kids_glossary_terms)
        text(R.string.kids_glossary_bridge).assertHasClickAction()
        text(R.string.kids_glossary_wind).assertDoesNotExist()
        assertEquals(0, navCalls)
        assertNull(state.value.quest)
        assertNull(state.value.position)
    }

    @Test @Config(qualifiers = "en-rUS-w480dp-h300dp-land-notnight-mdpi")
    fun englishOfflineTopicsAndUnavailableVoiceKeepTextReadable() {
        launch(AgeBand.PRO,
            Voice("network-en", Locale.US, Voice.QUALITY_HIGH, Voice.LATENCY_NORMAL, true, emptySet()))
        val topicButton = rule.activity.getString(R.string.kids_glossary_topics, rule.activity.getString(R.string.kids_glossary_all_topics))
        rule.onNodeWithText(topicButton).performScrollTo().performClick()
        tap(R.string.kids_glossary_water)
        text(R.string.kids_glossary_wind).assertDoesNotExist()
        text(R.string.kids_glossary_bridge).assertDoesNotExist()
        search().performScrollTo().performTextInput("nothing like this")
        text(R.string.kids_glossary_empty).performScrollTo().assertIsDisplayed()
        search().performScrollTo().performTextClearance()
        tap(R.string.kids_glossary_lock)
        text(R.string.kids_glossary_lock).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        val engine = shadowOf(requireNotNull(ShadowTextToSpeech.getLastTextToSpeechInstance()))
        rule.runOnIdle {
            engine.onInitListener.onInit(TextToSpeech.SUCCESS)
            assertTrue(engine.spokenTextList.isEmpty())
        }
        tap(R.string.kids_glossary_read)
        text(R.string.kids_glossary_read_unavailable).performScrollTo().assertIsDisplayed()
        text(R.string.kids_glossary_lock_text).performScrollTo().assertIsDisplayed()
        footer(R.string.lookout_pause).performClick()
        text(R.string.kids_glossary_lock_text).assertDoesNotExist()
        footer(R.string.lookout_resume).performClick()
        text(R.string.kids_glossary_lock_text).performScrollTo().assertIsDisplayed()
        assertTrue(engine.spokenTextList.isEmpty())
        assertEquals(0, navCalls)
    }

    @Test fun caseAndAccentsMatchOnlyBundledWords() {
        assertTrue(glossaryMatches("GRUN  Brücke", "Wildbrücke Grünbrücke Gruenbruecke"))
        assertTrue(glossaryMatches("GReeN-BRIDge", "Wildlife bridge green bridge ecoduct"))
        assertFalse(glossaryMatches("green bridge story", "Wildlife bridge green bridge ecoduct"))
        assertFalse(glossaryMatches("$$", "Canal lock boat"))
        assertTrue(glossaryMatches(" ", "Canal lock boat"))
    }
}
