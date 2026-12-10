package app.kiloquest

import android.app.Application
import android.media.MediaPlayer
import androidx.test.core.app.ApplicationProvider
import app.kiloquest.game.VoiceIndex
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowMediaPlayer

@Implements(MediaPlayer::class)
class ExplicitClipShadow : ShadowMediaPlayer() {
    enum class Failure { NONE, PREPARE, START }

    var failure = Failure.NONE

    @Implementation
    override fun isPlaying(): Boolean = error("native isPlaying is not a valid startup signal")

    @Implementation
    override fun prepare() {
        if (failure == Failure.PREPARE) throw IllegalStateException("synthetic prepare failure")
        super.prepare()
    }

    @Implementation
    override fun start() {
        if (failure == Failure.START) throw IllegalStateException("synthetic start failure")
        super.start()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, shadows = [ExplicitClipShadow::class])
@LooperMode(LooperMode.Mode.PAUSED)
class ExplicitReadAloudTest {
    private val priorLocale = Locale.getDefault()
    private val fallback = mutableListOf<String>()
    private val created = mutableListOf<ExplicitClipShadow>()
    private var failure = ExplicitClipShadow.Failure.NONE
    private lateinit var nav: NavController

    @Before fun setup() {
        Locale.setDefault(Locale.US)
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("kq", 0).edit().clear().commit()
        ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(2000, 0) }
        ShadowMediaPlayer.setCreateListener { _, shadow ->
            val clip = shadow as ExplicitClipShadow
            clip.failure = failure
            created += clip
        }
        nav = NavController(app)
    }

    @After fun cleanup() {
        if (::nav.isInitialized) {
            clips().stop()
            (field("scope").get(nav) as CoroutineScope).cancel()
        }
        ShadowMediaPlayer.resetStaticState()
        Locale.setDefault(priorLocale)
    }

    @Test fun synchronousPrepareFailureFallsBackExactlyOnceAndReleasesClip() {
        failure = ExplicitClipShadow.Failure.PREPARE
        nav.readExplicitly(KNOWN, { fallback += it })

        assertEquals(listOf(KNOWN), fallback)
        assertFalse(clips().isPlaying)
        assertEquals(ShadowMediaPlayer.State.END, created.single().state)
    }

    @Test fun synchronousStartFailureFallsBackExactlyOnceAndReleasesClip() {
        failure = ExplicitClipShadow.Failure.START
        nav.readExplicitly(KNOWN, { fallback += it })

        assertEquals(listOf(KNOWN), fallback)
        assertFalse(clips().isPlaying)
        assertEquals(ShadowMediaPlayer.State.END, created.single().state)
    }

    @Test fun aStartedClipDoesNotAlsoReadThroughTheFallback() {
        nav.readExplicitly(KNOWN, { fallback += it })

        assertTrue(fallback.isEmpty())
        assertTrue(clips().isPlaying)
        assertEquals(ShadowMediaPlayer.State.STARTED, created.single().state)
    }

    @Test fun explicitReadDoesNotMistakeExistingActiveOrQueuedHeadForItsOwnSuccess() {
        assertTrue(clips().play(KNOWN))
        assertTrue(clips().play(KNOWN))
        assertEquals(1, created.size)
        failure = ExplicitClipShadow.Failure.START
        nav.readExplicitly(KNOWN, { fallback += it })

        assertEquals(listOf(KNOWN), fallback)
        assertFalse(clips().isPlaying)
        assertEquals(listOf(ShadowMediaPlayer.State.END, ShadowMediaPlayer.State.END), created.map { it.state })
    }

    @Test fun unknownTextStillFallsBack() {
        nav.readExplicitly("Synthetic text without a Kilo recording", { fallback += it })
        assertEquals(1, fallback.size)
        assertTrue(created.isEmpty())
    }

    @Test fun knownTextWithMissingAssetStillFallsBack() {
        val missing = VoiceIndex(mapOf("en" to mapOf(VoiceIndex.hash(KNOWN) to "synthetic_missing_clip")))
        KiloVoicePlayer::class.java.getDeclaredField("index\$delegate")
            .apply { isAccessible = true }.set(clips(), lazyOf(missing))
        nav.readExplicitly(KNOWN) { fallback += it }

        assertEquals(listOf(KNOWN), fallback)
        assertTrue(created.isEmpty())
    }

    @Test fun disabledKiloVoiceStillUsesTheExistingExplicitFallbackWithoutStoppingOtherAudio() {
        assertTrue(clips().play(KNOWN))
        @Suppress("UNCHECKED_CAST")
        val state = field("_state").get(nav) as MutableStateFlow<UiState>
        state.value = state.value.copy(settings = state.value.settings.copy(kiloVoice = false))

        nav.readExplicitly(KNOWN) { fallback += it }
        assertEquals(listOf(KNOWN), fallback)
        assertEquals(ShadowMediaPlayer.State.STARTED, created.single().state)
    }

    @Test fun legacyAutomaticPathStillAdvertisesAnExistingClipOnSyncFailure() {
        failure = ExplicitClipShadow.Failure.PREPARE
        assertTrue(nav.speakAloud(KNOWN))
        assertFalse(clips().isPlaying)
        assertEquals(ShadowMediaPlayer.State.END, created.single().state)
    }

    private fun clips(): KiloVoicePlayer = field("kiloClips").get(nav) as KiloVoicePlayer
    private fun field(name: String) = NavController::class.java.getDeclaredField(name).apply { isAccessible = true }

    private companion object {
        const val KNOWN = "Find a wind turbine! Tap when you see one."
    }
}
