package app.kiloquest

import android.app.Application
import android.location.Location
import android.os.Bundle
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
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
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

        fun start() {
            AppNetwork.configure { true }
            (nav.field("tts").get(nav) as? TextToSpeech)?.shutdown()
            nav.field("tts").set(nav, tts)
            nav.field("engine").set(nav, GuidanceEngine(route))
            nav.field("planner").set(nav, AnnouncementPlanner(route))
            nav.field("laneAnnouncer").set(nav, LaneAnnouncer(route, listOf(lane)))
            // This bypasses live routing entirely; do not make background provider requests.
            nav.field("speedFetching").setBoolean(nav, true)
            @Suppress("UNCHECKED_CAST")
            val state = nav.field("_state").get(nav) as MutableStateFlow<UiState>
            state.value = state.value.copy(route = route, navigating = true, sicknessMode = false,
                settings = state.value.settings.copy(laneHints = true, naviVoice = true,
                    composedNavVoice = false, overspeedWarning = false, photoPrompts = false,
                    breakSuggestions = false))
            fix(120.0)
            assertStep(0, lane)
            assertEquals(listOf(normal), tts.calls)
            assertEquals(tts.startPlayingOnAccept, tts.busy)
            assertTrue(nav.field("lastNavSpokenAt").getLong(nav) > 0L)
        }

        // Advance the stored speech age rather than relying on Robolectric's wall clock.
        fun millisSinceLastNavSpeech(): Long = System.currentTimeMillis() -
            nav.field("lastNavSpokenAt").getLong(nav)

        fun ageLastSpeech() {
            nav.field("lastNavSpokenAt").setLong(nav, System.currentTimeMillis() - 60_000)
        }

        fun fix(meters: Double) {
            onLocation.invoke(nav, Location("synthetic").apply {
                latitude = 0.0
                longitude = 0.02 * meters / route.lengthMeters
                time = System.currentTimeMillis()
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
