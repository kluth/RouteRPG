package app.kiloquest

import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.kiloquest.game.AgeBand
import app.kiloquest.game.Quest
import app.kiloquest.game.QuestType
import app.kiloquest.link.Snapshot
import app.kiloquest.link.toDto
import app.kiloquest.link.toUiState
import app.kiloquest.ui.KiloQuestTheme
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
@Config(sdk=[34], application=android.app.Application::class, qualifiers="w390dp-h844dp-port-notnight-xxhdpi")
class PairedMiniCalmNoCatchUpTest {
    @get:Rule val rule=createAndroidComposeRule<ComponentActivity>()
    private fun text(id: Int)=rule.onNodeWithText(rule.activity.getString(id))
    private fun readButton()=rule.onNodeWithContentDescription(rule.activity.getString(R.string.mini_read_aloud))

    @After fun reset() {
        AppNetwork.configure { false }
        ShadowTextToSpeech.reset()
    }

    @Test fun calmTasksStaySilentAcrossMenuAndThenAllowManualReadAndFreshAutoSpeech() {
        AppNetwork.configure { false }
        ShadowTextToSpeech.reset()
        ShadowTextToSpeech.addVoice(Voice("synthetic-offline-test-voice", Locale.getDefault(),
            Voice.QUALITY_NORMAL,Voice.LATENCY_NORMAL,false,emptySet()))
        val normal=Quest("synthetic-normal","quest_windmill",QuestType.SPOTTING,0.0)
        val changed=Quest("synthetic-calm","quest_quiz_reindeer",QuestType.QUIZ,100.0)
        val hiddenLater=Quest("synthetic-calm-later","quest_windmill",QuestType.SPOTTING,200.0)
        val fresh=Quest("synthetic-fresh","quest_quiz_reindeer",QuestType.QUIZ,300.0)
        val seq1=Snapshot(seq=1,navigating=true,curvy=false)
        val host=mutableStateOf(seq1)
        var skips=0
        val automaticCalls=java.util.concurrent.CopyOnWriteArrayList<String>()
        val explicitCalls=java.util.concurrent.CopyOnWriteArrayList<String>()
        val actions=object : KidsActions {
            override fun answerQuest(choice: Int?) {}
            override fun skipQuest() { skips++ }
            override fun dismissFeedback() {}
            override fun showKids(show: Boolean) {}
            override fun requestToilet() {}
            override fun setAvatar(emoji: String) {}
            override fun setRealMap(on: Boolean) {}
            override fun speakAloud(text: String): Boolean { automaticCalls.add(text); return false }
            override fun speakAloudExplicitly(text: String): Boolean { explicitCalls.add(text); return false }
            // Match RemoteActions: inherited false for speakAloud and speakAloudExplicitly;
            // this exercises real Compose local TTS fallback with no connected hardware.
        }
        rule.setContent {
            KiloQuestTheme(dark=false) { KidsScreen(host.value.toUiState(AgeBand.MINI,ownRealMap=false),actions) }
        }
        val engine=requireNotNull(ShadowTextToSpeech.getLastTextToSpeechInstance())
        var speech=shadowOf(engine)
        val normalText=rule.activity.questSpeech(normal,withOptions=true)
        val changedText=rule.activity.questSpeech(changed,withOptions=true)
        val lookText=rule.activity.getString(R.string.sickness_look_out)
        assertTrue(listOf(normalText,changedText,lookText).distinct().size==3)
        rule.runOnIdle {
            val fixtureVoice=requireNotNull(selectLocalVoice(engine.voices,Locale.getDefault()))
            assertFalse(fixtureVoice.isNetworkConnectionRequired)
            assertEquals("Fixture local engine readiness", TextToSpeech.SUCCESS,
                engine.speakLocal("unique synthetic fixture readiness control",TextToSpeech.QUEUE_FLUSH,"fixture-probe"))
            assertTrue(speech.spokenTextList.contains("unique synthetic fixture readiness control"))
            speech.onInitListener.onInit(TextToSpeech.SUCCESS) // Ready synthetic TTS, no system voice process.
            host.value=seq1.copy(seq=2,quest=normal.toDto())
        }
        text(R.string.kids_home_mission_current).assertIsDisplayed()
        rule.runOnIdle {
            assertEquals("automatic dispatch payloads: $automaticCalls", listOf(normalText),automaticCalls.toList())
            assertEquals("local TTS payloads: ${speech.spokenTextList}",1,speech.spokenTextList.count { it==normalText })
        }
        rule.runOnIdle {
            host.value=host.value.copy(seq=3,curvy=true)
        }
        text(R.string.sickness_look_out).assertIsDisplayed()
        rule.mainClock.advanceTimeBy(850)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(850))
        rule.runOnIdle { assertEquals("look-out dispatches: $automaticCalls",1,speech.spokenTextList.count { it==lookText }) }
        text(R.string.kids_home_mission_current).assertDoesNotExist()
        readButton().assertDoesNotExist()
        text(R.string.mini_not_yet).assertDoesNotExist()
        assertEquals(0,speech.spokenTextList.count { it==changedText })
        rule.runOnIdle {
            assertTrue(host.value.toUiState(AgeBand.MINI).remote)
            assertFalse(AppNetwork.allowed)
            host.value=host.value.copy(seq=4,quest=changed.toDto())
        }
        text(R.string.sickness_look_out).assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(listOf(normalText, lookText), automaticCalls.toList())
            assertEquals(0,speech.spokenTextList.count { it==changedText })
        }
        text(R.string.kids_home_mission_current).assertDoesNotExist()
        readButton().assertDoesNotExist()
        text(R.string.mini_not_yet).assertDoesNotExist()
        assertEquals(0,skips)
        assertEquals(1,speech.spokenTextList.count { it==lookText })
        rule.runOnIdle { host.value=host.value.copy(seq=5,quest=hiddenLater.toDto()) }
        text(R.string.sickness_look_out).assertIsDisplayed()
        rule.runOnIdle { assertEquals(listOf(normalText,lookText),automaticCalls.toList()) }
        rule.runOnIdle { host.value=host.value.copy(seq=6,quest=changed.toDto()) }
        text(R.string.sickness_look_out).assertIsDisplayed()
        rule.runOnIdle { host.value=host.value.copy(seq=7,quest=changed.toDto()) }
        text(R.string.sickness_look_out).assertIsDisplayed()
        rule.runOnIdle { host.value=host.value.copy(seq=8,curvy=false) }
        text(R.string.kids_home_mission_current).assertIsDisplayed()
        assertEquals(0,speech.spokenTextList.count { it==changedText }) // no catch-up on curve exit
        val unchangedSnapshot=host.value
        val beforeMenu=automaticCalls.toList()
        val back=rule.onNodeWithContentDescription(rule.activity.getString(R.string.kids_tile_back))
        tick()
        text(R.string.kids_bar_more).performClick()
        text(R.string.kids_more_title).assertIsDisplayed()
        text(R.string.kids_home_mission_current).assertDoesNotExist()
        rule.runOnIdle { assertEquals(beforeMenu,automaticCalls.toList()) }
        tick()
        text(R.string.kids_tile_games).performScrollTo().performClick()
        text(R.string.kids_games_title).assertIsDisplayed()
        rule.runOnIdle { assertEquals(beforeMenu,automaticCalls.toList()) }
        back.performClick()
        text(R.string.kids_more_title).assertIsDisplayed()
        rule.runOnIdle { assertEquals(beforeMenu,automaticCalls.toList()) }
        back.performClick()
        text(R.string.kids_home_mission_current).assertIsDisplayed()
        rule.runOnIdle {
            assertSame(unchangedSnapshot,host.value)
            assertEquals(beforeMenu,automaticCalls.toList())
            assertEquals(1,automaticCalls.count { it==lookText })
            val remountedEngine=requireNotNull(ShadowTextToSpeech.getLastTextToSpeechInstance())
            assertNotSame(engine,remountedEngine)
            assertTrue(speech.isShutdown)
            speech=shadowOf(remountedEngine)
            assertTrue(speech.spokenTextList.isEmpty())
            speech.onInitListener.onInit(TextToSpeech.SUCCESS)
        }
        tick()
        readButton().performScrollTo().performClick()
        rule.runOnIdle {
            assertEquals(listOf(changedText),explicitCalls.toList())
            assertEquals(1,speech.spokenTextList.count { it==changedText })
        }
        tick()
        text(R.string.mini_not_yet).performScrollTo().performClick()
        rule.runOnIdle {
            assertEquals(1,skips)
            assertEquals(1,speech.spokenTextList.count { it==changedText })
            assertFalse(AppNetwork.allowed)
            host.value=host.value.copy(seq=9,quest=fresh.toDto())
        }
        text(R.string.kids_home_mission_current).assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(beforeMenu + rule.activity.questSpeech(fresh,withOptions=true), automaticCalls.toList())
            assertEquals(2,speech.spokenTextList.count { it==changedText }) // identical text, distinct fresh quest
        }
    }

    private fun tick() {
        rule.waitForIdle()
        ShadowSystemClock.advanceBy(Duration.ofMillis(750))
        Thread.sleep(550)
        rule.waitForIdle()
    }
}
