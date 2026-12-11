package app.kiloquest

import android.app.Application
import android.media.MediaPlayer
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.kiloquest.game.Quest
import app.kiloquest.game.QuestKind
import app.kiloquest.game.QuestType
import app.kiloquest.game.VoiceIndex
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.ShadowMediaPlayer.MediaInfo
import org.robolectric.shadows.ShadowMediaPlayer.State

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS")
@LooperMode(LooperMode.Mode.PAUSED)
class ExplicitReadLateErrorTest {
    private lateinit var nav: NavController
    private lateinit var app: Application
    private lateinit var original: Locale
    private lateinit var textA: String
    private lateinit var textB: String
    private val fallback = mutableListOf<String>()

    @Before fun setup() {
        original = Locale.getDefault()
        Locale.setDefault(Locale.US)
        AppNetwork.configure { false }
        app = ApplicationProvider.getApplicationContext()
        nav = NavController(app)
        ShadowMediaPlayer.setMediaInfoProvider { MediaInfo(1_000, 0) }
        textA = questReadText("quest_quiz_oresund")
        textB = questReadText("quest_quiz_reindeer")
        assertNotEquals(textA, textB)
        val index = VoiceIndex.parse(app.assets.open("kilo_voice/manifest.json").bufferedReader().use { it.readText() })
        assertEquals("quest_quiz_oresund.opts", index.idFor("en", textA))
        assertEquals("quest_quiz_reindeer.opts", index.idFor("en", textB))
    }

    @After fun cleanup() {
        if (::nav.isInitialized) {
            player().stop()
            (NavController::class.java.getDeclaredField("scope").apply { isAccessible = true }.get(nav) as CoroutineScope).cancel()
        }
        ShadowMediaPlayer.resetStaticState()
        AppNetwork.configure { false }
        Locale.setDefault(original)
    }

    @Test fun activePostStartErrorStillDoesNotCallFallback_knownSeparateGap() {
        // Synthesized framework error after start; no codec/audio hardware or I/O failure injection.
        ShadowMediaPlayer.setMediaInfoProvider {
            MediaInfo(1000, 0).apply { scheduleErrorAtOffset(75, MediaPlayer.MEDIA_ERROR_UNKNOWN, 0) }
        }
        val mp = tap(textA)
        assertEquals(State.STARTED, shadowOf(mp).state)
        assertEquals(emptyList<String>(), fallback)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        assertFalse(player().isPlaying)
        // Characterization only: asynchronous fallback remains a separate known gap.
        assertEquals(emptyList<String>(), fallback)
    }

    @Test fun injectedObsoleteErrorCannotStopNewRead() {
        val a = tap(textA)
        val b = tap(textB)
        assertNotSame(a, b)
        assertEquals(State.END, shadowOf(a).state)
        assertEquals(State.STARTED, shadowOf(b).state)
        // App callback boundary only. Real AOSP may discard a callback after release.
        shadowOf(a).invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, 0)
        assertSame(b, active())
        assertEquals(State.STARTED, shadowOf(b).state)
        assertEquals(emptyList<String>(), fallback)
    }

    @Test fun injectedObsoleteCompletionCannotStopNewRead() {
        val a = tap(textA)
        val obsolete = shadowOf(a).onCompletionListener
        val b = tap(textB)
        assertEquals(State.END, shadowOf(a).state)
        assertEquals(State.STARTED, shadowOf(b).state)
        // Invoke the listener captured before A's release; this is not a platform delivery claim.
        obsolete.onCompletion(a)
        assertSame(b, active())
        assertEquals(State.STARTED, shadowOf(b).state)
        assertEquals(emptyList<String>(), fallback)
    }

    @Test fun alreadySupportedSynchronousFailureInvokesFallbackOnce() {
        ShadowMediaPlayer.setMediaInfoProvider { throw IllegalStateException("fixture synchronous media bootstrap") }
        nav.readExplicitly(textA, fallback::add)
        assertNull(active())
        assertEquals(listOf(textA), fallback)
    }

    @Test fun normalCompletionDoesNotInvokeFallback() {
        val mp = tap(textA)
        assertEquals(State.STARTED, shadowOf(mp).state)
        shadowOf(Looper.getMainLooper()).idleFor(1100, TimeUnit.MILLISECONDS)
        assertFalse(player().isPlaying)
        assertEquals(emptyList<String>(), fallback)
    }

    @Test fun validCompletionAdvancesQueuedClipButReplayCannotAdvanceItAgain() {
        val a = tap(textA)
        assertTrue(player().play(textB))
        assertSame(a, active())
        val finished = shadowOf(a).onCompletionListener
        finished.onCompletion(a)
        val b = requireNotNull(active())
        assertNotSame(a, b)
        assertEquals(State.STARTED, shadowOf(b).state)
        finished.onCompletion(a)
        assertSame(b, active())
        assertEquals(State.STARTED, shadowOf(b).state)
        assertEquals(emptyList<String>(), fallback)
    }

    @Test fun validErrorStillAdvancesQueuedClipButReplayCannotAdvanceItAgain() {
        val a = tap(textA)
        assertTrue(player().play(textB))
        assertSame(a, active())
        shadowOf(a).invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, 0)
        val b = requireNotNull(active())
        assertNotSame(a, b)
        assertEquals(State.STARTED, shadowOf(b).state)
        shadowOf(a).invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, 0)
        assertSame(b, active())
        assertEquals(State.STARTED, shadowOf(b).state)
        assertEquals(emptyList<String>(), fallback)
    }

    private fun questReadText(key: String): String = app.questSpeech(
        Quest(key, key, QuestType.QUIZ, 0.0, kind = QuestKind.CHOICE,
            optionKeys = (1..3).map { key + "_opt" + it }, correctIndex = 0), withOptions = true,
    )

    private fun tap(text: String): MediaPlayer {
        nav.readExplicitly(text, fallback::add)
        assertEquals(emptyList<String>(), fallback)
        return requireNotNull(active()) { "Clip did not start" }
    }

    private fun player(): KiloVoicePlayer = NavController::class.java.getDeclaredField("kiloClips")
        .apply { isAccessible = true }.get(nav) as KiloVoicePlayer

    private fun active(): MediaPlayer? = KiloVoicePlayer::class.java.getDeclaredField("player")
        .apply { isAccessible = true }.get(player()) as? MediaPlayer
}
