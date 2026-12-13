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
import app.kiloquest.ui.kids.OralGame
import app.kiloquest.ui.kids.oralCards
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
class KidsOralCardsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() { AppNetwork.configure { false }; ShadowTextToSpeech.reset() }

    private var navCalls = 0
    private fun str(id: Int) = rule.activity.getString(id)
    private fun text(id: Int) = rule.onNodeWithText(str(id))
    private fun tap(id: Int) = text(id).performScrollTo().performClick()
    private fun pause() = text(R.string.oral_pause).assertIsDisplayed().assertHeightIsAtLeast(56.dp)
    private fun activeTts(): ShadowTextToSpeech =
        shadowOf(requireNotNull(ShadowTextToSpeech.getLastTextToSpeechInstance()))

    private fun launch(band: AgeBand, game: OralGame, locale: Locale, networkOnly: Boolean = false): androidx.compose.runtime.MutableState<UiState> {
        ShadowTextToSpeech.reset()
        ShadowTextToSpeech.addVoice(Voice("fixture", locale, Voice.QUALITY_NORMAL, Voice.LATENCY_NORMAL, networkOnly, emptySet()))
        AppNetwork.configure { error("Offline game must not consult network consent") }
        rule.runOnUiThread {
            Settings.Global.putInt(rule.activity.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 1)
            shadowOf(rule.activity.getSystemService(ConnectivityManager::class.java)).setActiveNetworkInfo(null)
        }
        val state = mutableStateOf(UiState(ageBand = band, localDevice = true, realMap = false, points = 23))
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
        Thread.sleep(450)
        tap(R.string.kids_tile_games)
        text(R.string.kids_games_title).assertExists()
        tap(game.title)
        text(game.intro).assertExists()
        text(R.string.oral_read).assertDoesNotExist()
        assertNull(ShadowTextToSpeech.getLastTextToSpeechInstance())
        return state
    }

    @Test @Config(qualifiers="de-rDE-w320dp-h480dp-port-notnight-mdpi")
    fun windowStoryReadsOpenerAndOralTurnsOnlyOnDemandThenRetainsChoiceInPause() {
        val state = launch(AgeBand.MINI, OralGame.STORY, Locale.GERMANY)
        text(R.string.oral_bridge_keeper).assertDoesNotExist()
        text(R.string.oral_cloud_post).assertDoesNotExist()
        tap(R.string.oral_dragon)
        text(R.string.oral_dragon_text).assertExists()
        text(R.string.oral_story_turns).assertExists()
        val engine = activeTts()
        rule.runOnIdle { engine.onInitListener.onInit(TextToSpeech.SUCCESS); assertTrue(engine.spokenTextList.isEmpty()) }
        val top = pause().fetchSemanticsNode().boundsInRoot.top
        tap(R.string.oral_read)
        rule.runOnIdle { assertEquals(listOf(str(R.string.oral_dragon_text) + " " + str(R.string.oral_story_turns)), engine.spokenTextList) }
        assertEquals(top, pause().fetchSemanticsNode().boundsInRoot.top)
        pause().performClick()
        text(R.string.oral_dragon_text).assertDoesNotExist()
        rule.runOnIdle { assertTrue(engine.isStopped && engine.isShutdown) }
        text(R.string.oral_resume).performClick()
        text(R.string.oral_dragon_text).assertExists()
        rule.runOnIdle { assertTrue(activeTts().spokenTextList.isEmpty()) }
        tap(R.string.oral_skip)
        tap(R.string.oral_hat)
        text(R.string.oral_hat_text).assertExists()
        assertEquals(23, state.value.points)
        assertEquals(0, navCalls)
    }

    @Test @Config(qualifiers="en-rUS-w480dp-h300dp-land-notnight-mdpi")
    fun sharedObservationKeepsItsOwnOptionalQuestionAndOnlyReadsExplicitActions() {
        val state = launch(AgeBand.PRO, OralGame.DUO, Locale.US)
        tap(R.string.oral_duo_bridge)
        text(R.string.oral_duo_bridge_text).assertExists()
        text(R.string.oral_duo_bridge_extra).assertDoesNotExist()
        val engine = activeTts()
        rule.runOnIdle { engine.onInitListener.onInit(TextToSpeech.SUCCESS); assertTrue(engine.spokenTextList.isEmpty()) }
        tap(R.string.oral_read)
        rule.runOnIdle { assertEquals(listOf(str(R.string.oral_duo_bridge_text)), engine.spokenTextList) }
        tap(R.string.oral_duo_show_extra)
        text(R.string.oral_duo_bridge_extra).assertExists()
        rule.runOnIdle { assertEquals(1, engine.spokenTextList.size) }
        tap(R.string.oral_duo_read_extra)
        rule.runOnIdle { assertEquals(listOf(str(R.string.oral_duo_bridge_text), str(R.string.oral_duo_bridge_extra)), engine.spokenTextList) }
        pause().performClick()
        text(R.string.oral_duo_bridge_extra).assertDoesNotExist()
        text(R.string.oral_resume).performClick()
        text(R.string.oral_duo_bridge_extra).assertExists()
        rule.runOnIdle { state.value = state.value.copy(navigating = true, curvy = true) }
        text(R.string.sickness_look_out).assertExists()
        text(R.string.oral_duo_read_extra).assertDoesNotExist()
        rule.runOnIdle { state.value = state.value.copy(curvy = false, navigating = false) }
        text(R.string.oral_duo_bridge_extra).assertExists()
        tap(R.string.oral_skip)
        tap(R.string.oral_duo_roof)
        text(R.string.oral_duo_roof_text).assertExists()
        text(R.string.oral_duo_roof_extra).assertDoesNotExist()
        assertEquals(0, navCalls)
    }

    @Test @Config(qualifiers="de-rDE-w320dp-h480dp-port-notnight-mdpi")
    fun oralWordChainRejectsNetworkVoiceAndOnlyChangesOnChosenNewStartWord() {
        launch(AgeBand.EXPLORER, OralGame.CHAIN, Locale.GERMANY, networkOnly = true)
        tap(R.string.oral_bus)
        val first = rule.activity.getString(R.string.oral_chain_example, "Bus", "S", "Sonne")
        rule.onNodeWithText(first).assertExists()
        val engine = activeTts()
        rule.runOnIdle { engine.onInitListener.onInit(TextToSpeech.SUCCESS); assertTrue(engine.spokenTextList.isEmpty()) }
        tap(R.string.oral_read)
        text(R.string.oral_read_unavailable).performScrollTo().assertIsDisplayed()
        rule.runOnIdle { assertTrue(engine.spokenTextList.isEmpty()) }
        pause().performClick()
        rule.onNodeWithText(first).assertDoesNotExist()
        text(R.string.oral_resume).performClick()
        rule.onNodeWithText(first).assertExists()
        tap(R.string.oral_chain_choose)
        rule.onNodeWithText(first).assertDoesNotExist()
        tap(R.string.oral_moon)
        rule.onNodeWithText(rule.activity.getString(R.string.oral_chain_example, "Mond", "D", "Dach")).assertExists()
        assertEquals(0, navCalls)
    }

    @Test @Config(qualifiers="en-rUS-w480dp-h300dp-land-notnight-mdpi")
    fun wordChainReadsItsEntireExampleOnlyAfterTapAndCanPlayWithNothingDisplayed() {
        val state = launch(AgeBand.PRO, OralGame.CHAIN, Locale.US)
        tap(R.string.oral_kite)
        val example = rule.activity.getString(R.string.oral_chain_example, "Kite", "E", "Egg")
        rule.onNodeWithText(example).assertExists()
        val engine = activeTts()
        rule.runOnIdle { engine.onInitListener.onInit(TextToSpeech.SUCCESS); assertTrue(engine.spokenTextList.isEmpty()) }
        tap(R.string.oral_read)
        rule.runOnIdle { assertEquals(listOf(example), engine.spokenTextList) }
        pause().performClick()
        rule.onNodeWithText(example).assertDoesNotExist()
        rule.runOnIdle { assertTrue(engine.isStopped && engine.isShutdown) }
        text(R.string.oral_resume).performClick()
        rule.onNodeWithText(example).assertExists()
        rule.runOnIdle { assertTrue(activeTts().spokenTextList.isEmpty()) }
        assertEquals(23, state.value.points)
        assertEquals(0, navCalls)
    }

    @Test fun everyAgeHasItsOwnStoryAndEveryBundledChainActuallyLinksInBothLanguages() {
        val sets = AgeBand.entries.map { age -> oralCards(OralGame.STORY, age).map { it.label } }
        assertEquals(listOf(2, 2, 2), sets.map { it.size })
        assertEquals(6, sets.flatten().distinct().size)
        for (locale in listOf(Locale.GERMANY, Locale.US)) {
            val context = rule.activity.createConfigurationContext(android.content.res.Configuration(rule.activity.resources.configuration)
                .apply { setLocale(locale) })
            val cards = oralCards(OralGame.CHAIN, AgeBand.PRO)
            assertEquals(3, cards.size)
            for (card in cards) assertEquals(context.getString(card.content).last().uppercaseChar(),
                context.getString(card.exampleWord).first().uppercaseChar())
        }
        assertEquals(3, oralCards(OralGame.DUO, AgeBand.MINI).count { it.extra != 0 })
    }
}
