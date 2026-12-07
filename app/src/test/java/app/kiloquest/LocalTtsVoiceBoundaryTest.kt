package app.kiloquest

import android.app.Application
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LocalTtsVoiceBoundaryTest {
    @Test
    fun successfulSelectionCannotSpeakThroughASubstitutedNetworkVoice() {
        val installed = germanVoice(network = false)
        val substituted = germanVoice(network = true)
        val engine = object : TextToSpeech(RuntimeEnvironment.getApplication(), null) {
            var attempted: Voice? = null
            var speakCalls = 0

            override fun getVoices(): Set<Voice> = setOf(installed)

            override fun setVoice(voice: Voice): Int {
                attempted = voice
                return SUCCESS
            }

            // Same identity, but the effective engine voice no longer works offline.
            override fun getVoice(): Voice = substituted

            override fun speak(text: CharSequence, queueMode: Int, params: Bundle?, utteranceId: String): Int {
                speakCalls++
                return SUCCESS
            }
        }

        try {
            val result = engine.speakLocal(
                "Siehst du eine Brücke?", TextToSpeech.QUEUE_FLUSH, "kq-kids-read", Locale.GERMANY,
            )
            assertSame(installed, engine.attempted)
            assertEquals(TextToSpeech.ERROR, result)
            assertEquals(0, engine.speakCalls)
        } finally {
            engine.shutdown()
        }
    }

    private fun germanVoice(network: Boolean) = Voice(
        "de-test", Locale.GERMANY, Voice.QUALITY_NORMAL, Voice.LATENCY_NORMAL, network, emptySet(),
    )
}
