package app.kiloquest

import android.app.Application
import android.location.Location
import android.media.MediaPlayer
import android.os.Bundle
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import app.kiloquest.nav.AnnouncementPlanner
import app.kiloquest.nav.GuidanceEngine
import app.kiloquest.nav.Lane
import app.kiloquest.nav.LaneAnnouncer
import app.kiloquest.nav.LaneGuidance
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.Maneuver
import app.kiloquest.nav.Polyline
import app.kiloquest.nav.Route
import app.kiloquest.nav.SpokenLang
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class NavLaneSpeechBoundaryTest {
    @Test fun laneForPassedManeuverIsNotSpokenWhenAudioBecomesIdle() = scenario { f ->
        f.start()
        f.ageLastSpeech()
        f.fix(130.0)
        f.assertStep(0, f.lane)
        assertEquals(listOf(f.normal), f.tts.calls)

        f.fix(303.0)
        f.assertStep(1, null)
        assertEquals(listOf(f.normal), f.tts.calls)
        f.tts.busy = false
        f.fix(320.0)
        f.assertStep(1, null)
        assertEquals(listOf(f.normal), f.tts.calls)
    }

    @Test fun laneForCurrentManeuverSpeaksOnceAfterOrdinarySpeech() = scenario { f ->
        f.start()
        f.tts.busy = false
        f.ageLastSpeech()
        f.fix(131.0)
        f.assertStep(0, f.lane)
        val optional = f.app.getString(R.string.lane_hint_left) to TextToSpeech.QUEUE_FLUSH
        assertEquals(listOf(f.normal, optional), f.tts.calls)
        f.tts.busy = false
        f.ageLastSpeech()
        f.fix(132.0)
        f.assertStep(0, f.lane)
        assertEquals(listOf(f.normal, optional), f.tts.calls)
    }

    @Test fun laneDoesNotFlushOrdinarySpeechBeforePlaybackStarts() = scenario { f ->
        f.tts.startPlayingOnAccept = false
        var ageAtFirstPoll: Long? = null
        f.tts.observePlaybackPoll = {
            if (f.tts.calls.size == 1 && ageAtFirstPoll == null) {
                ageAtFirstPoll = f.millisSinceLastNavSpeech()
            }
        }
        f.start()
        assertFalse(f.tts.busy)
        val observedAge = ageAtFirstPoll
        assertNotNull("no playback-status check after accepted ordinary speech", observedAge)
        assertTrue("ordinary speech not fresh at playback poll: $observedAge ms", observedAge!! in 0L until 2_000L)
        f.assertStep(0, f.lane)
        assertEquals(listOf(f.normal), f.tts.calls)
    }

    @Test fun laneForPassedManeuverDoesNotInterruptOrFollowComposedLocalTurn() = composedScenario { f ->
        val distanceClip = f.currentClip()!!
        f.ageLastSpeech()
        f.fix(130.0)
        f.assertStep(0, f.lane)
        assertSame("lane must not interrupt the playing distance clip", distanceClip, f.currentClip())
        assertTrue(f.tts.calls.isEmpty())

        f.finishClip()
        val turnClip = f.currentClip()!!
        assertNotSame(distanceClip, turnClip)
        f.fix(303.0)
        f.assertStep(1, null)
        assertSame("the second local clip remains active across the fix", turnClip, f.currentClip())
        f.finishClip()
        assertNull(f.currentClip())
        f.fix(320.0)
        f.assertStep(1, null)
        assertTrue("lane for step A must not play at step B", f.tts.calls.isEmpty())
    }

    @Test fun laneForCurrentManeuverCanSpeakAfterBothComposedClips() = composedScenario { f ->
        f.ageLastSpeech()
        f.finishClip()
        f.fix(130.0)
        f.assertStep(0, f.lane)
        assertTrue("the second clip still owns playback", f.tts.calls.isEmpty())
        f.finishClip()
        assertNull(f.currentClip())
        f.fix(131.0)
        assertEquals(listOf(f.app.getString(R.string.lane_hint_left) to TextToSpeech.QUEUE_FLUSH), f.tts.calls)
    }

    @Test fun laneIsHiddenAndSilentOffRouteEvenWhenPreviousManeuverIndexRemains() = composedScenario { f ->
        f.ageLastSpeech()
        f.finishClip()
        f.finishClip()
        assertNull(f.currentClip())
        assertFalse(f.tts.busy)

        // Stay near step A along the route but move >100 m across it. Cooldown keeps the
        // synthetic scenario out of the rerouting provider; an off-route fix must still hide lanes.
        f.fixOffRoute(131.0)
        f.assertStep(0, null)
        assertTrue(f.isOffRoute())
        assertTrue("idle audio must not announce an off-route lane", f.tts.calls.isEmpty())

        f.fix(132.0)
        f.assertStep(0, f.lane)
        assertFalse(f.isOffRoute())
        assertEquals(listOf(f.app.getString(R.string.lane_hint_left) to TextToSpeech.QUEUE_FLUSH), f.tts.calls)
    }

    private fun composedScenario(run: (Fixture) -> Unit) {
        val priorLocale = Locale.getDefault()
        Locale.setDefault(Locale.GERMAN)
        ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(20_000, 0) }
        try {
            scenario { f ->
                f.start(composed = true)
                run(f)
            }
        } finally {
            ShadowMediaPlayer.resetStaticState()
            Locale.setDefault(priorLocale)
        }
    }

    private fun scenario(run: (Fixture) -> Unit) {
        val f = Fixture()
        try { run(f) } finally { f.close() }
    }

    private class Fixture {
        val app = RuntimeEnvironment.getApplication()
        private val nav = NavController(app)
        private val line = Polyline(listOf(LatLon(0.0, 0.0), LatLon(0.0, 0.02)))
        private val route = Route(line, listOf(
            Maneuver(15, "Turn A", null, null, emptyList(), 300.0, 1_000.0),
            Maneuver(10, "Turn B", null, null, emptyList(), 1_300.0, 900.0),
            Maneuver(4, "Arrive", null, null, emptyList(), line.lengthMeters, 0.0),
        ), line.lengthMeters, 200.0)
        val lane = LaneGuidance(300.0, listOf(
            Lane(listOf("left"), valid = true, active = true),
            Lane(listOf("right"), valid = false, active = false),
        ))
        val tts = RecordingTts(app)
        val normal = "Turn A" to TextToSpeech.QUEUE_FLUSH
        private val onLocation = NavController::class.java.getDeclaredMethod("onLocation", Location::class.java)
            .apply { isAccessible = true }

        private fun clips(): KiloVoicePlayer = nav.field("kiloClips").get(nav) as KiloVoicePlayer

        fun currentClip(): MediaPlayer? = clips().let { clipPlayer ->
            KiloVoicePlayer::class.java.getDeclaredField("player").apply { isAccessible = true }
                .get(clipPlayer) as MediaPlayer?
        }

        fun finishClip() {
            shadowOf(checkNotNull(currentClip())).invokeCompletionListener()
        }

        fun start(composed: Boolean = false) {
            AppNetwork.configure { true }
            (nav.field("tts").get(nav) as? TextToSpeech)?.shutdown()
            nav.field("tts").set(nav, tts)
            nav.field("engine").set(nav, GuidanceEngine(route))
            nav.field("planner").set(nav, AnnouncementPlanner(route, spokenLang = SpokenLang.DE.takeIf { composed }))
            nav.field("laneAnnouncer").set(nav, LaneAnnouncer(route, listOf(lane)))
            // This bypasses live routing entirely; do not make background provider requests.
            nav.field("speedFetching").setBoolean(nav, true)
            @Suppress("UNCHECKED_CAST")
            val state = nav.field("_state").get(nav) as MutableStateFlow<UiState>
            state.value = state.value.copy(route = route, navigating = true, sicknessMode = false,
                settings = state.value.settings.copy(laneHints = true, naviVoice = true,
                    composedNavVoice = composed, overspeedWarning = false, photoPrompts = false,
                    breakSuggestions = false))
            fix(120.0)
            assertStep(0, lane)
            if (composed) {
                for (id in listOf("nav_in_200m", "nav_left")) {
                    app.assets.openFd("kilo_voice/de/$id.ogg").use { assertTrue(it.length > 0) }
                }
                val clip = currentClip()
                assertNotNull("ordinary turn must use packaged local audio, not fallback TTS", clip)
                assertTrue(clip!!.isPlaying)
                val queue = KiloVoicePlayer::class.java.getDeclaredField("queue").apply { isAccessible = true }
                    .get(clips()) as ArrayDeque<*>
                assertEquals(listOf("kilo_voice/de/nav_left.ogg"), queue.toList())
                assertFalse(tts.busy)
                assertTrue(tts.calls.isEmpty())
            } else {
                assertEquals(listOf(normal), tts.calls)
                assertEquals(tts.startPlayingOnAccept, tts.busy)
            }
            assertTrue(nav.field("lastNavSpokenAt").getLong(nav) > 0L)
        }

        // Advance the stored speech age rather than relying on Robolectric's wall clock.
        fun millisSinceLastNavSpeech(): Long = System.currentTimeMillis() -
            nav.field("lastNavSpokenAt").getLong(nav)

        fun ageLastSpeech() {
            nav.field("lastNavSpokenAt").setLong(nav, System.currentTimeMillis() - 60_000)
        }

        fun isOffRoute(): Boolean = checkNotNull(nav.state.value.guidance).isOffRoute

        fun fixOffRoute(meters: Double) {
            val cooldown = System.currentTimeMillis()
            val lastReroute = nav.field("lastReroute")
            lastReroute.setLong(nav, cooldown)
            fix(meters, latitudeDegrees = 0.001)
            assertEquals("the off-route case must stay within the reroute cooldown", cooldown, lastReroute.getLong(nav))
        }

        fun fix(meters: Double, latitudeDegrees: Double = 0.0) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(1))
            onLocation.invoke(nav, Location("synthetic").apply {
                latitude = latitudeDegrees
                longitude = 0.02 * meters / route.lengthMeters
                time = System.currentTimeMillis()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            })
        }

        fun assertStep(index: Int, expected: LaneGuidance?) {
            val state = nav.state.value
            assertEquals(index, state.guidance?.nextManeuverIndex)
            assertEquals(expected, state.lanes)
        }

        fun close() {
            AppNetwork.configure { false }
            (nav.field("scope").get(nav) as CoroutineScope).cancel()
            clips().stop()
            tts.shutdown()
        }
    }

    private class RecordingTts(app: Application) : TextToSpeech(app, null) {
        var busy = false
        var startPlayingOnAccept = true
        var observePlaybackPoll: (() -> Unit)? = null
        val calls = mutableListOf<Pair<String, Int>>()
        private val local = Voice("test-local", Locale.getDefault(), Voice.QUALITY_NORMAL,
            Voice.LATENCY_NORMAL, false, emptySet())
        override fun isSpeaking(): Boolean {
            observePlaybackPoll?.invoke()
            return busy
        }
        override fun getVoices(): Set<Voice> = setOf(local)
        override fun getVoice() = local
        override fun setVoice(voice: Voice) = SUCCESS
        override fun speak(text: CharSequence, queueMode: Int, params: Bundle?, utteranceId: String): Int {
            calls += text.toString() to queueMode
            busy = startPlayingOnAccept
            return SUCCESS
        }
    }
}

private fun NavController.field(name: String) = javaClass.getDeclaredField(name).apply { isAccessible = true }
