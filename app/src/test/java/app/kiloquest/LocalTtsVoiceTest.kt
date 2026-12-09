package app.kiloquest

import android.app.Application
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LocalTtsVoiceTest {
    private fun voice(name: String, locale: Locale, network: Boolean = false, features: Set<String> = emptySet()) =
        Voice(name, locale, Voice.QUALITY_NORMAL, Voice.LATENCY_NORMAL, network, features)

    @Test fun defaultsAndOtherLanguagesAreNotFallbacks() {
        val choices = listOf(voice("online-de", Locale.GERMANY, network = true), voice("local-en", Locale.US))
        assertNull(selectLocalVoice(choices, Locale.GERMANY))
    }

    @Test fun installedLocalVoiceWinsWithoutNetworkOrDownload() {
        val missing = voice("missing-de", Locale.GERMANY, features = setOf(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))
        val local = voice("local-de", Locale.GERMANY)
        assertSame(local, selectLocalVoice(listOf(voice("online-de", Locale.GERMANY, network = true), missing, local), Locale.GERMANY))
        assertFalse(FamilyVoicePolicy.allowCloud)
    }
}
