package app.kiloquest

import android.app.Application
import android.content.Context
import android.speech.SpeechRecognizer
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, shadows = [VoiceAnswersPrivacyTest.OfflineUnavailable::class])
class VoiceAnswersPrivacyTest {
    @Implements(SpeechRecognizer::class)
    class OfflineUnavailable {
        companion object {
            @JvmStatic
            @Implementation
            fun isOnDeviceRecognitionAvailable(context: Context): Boolean = false

            @JvmStatic
            @Implementation
            fun isRecognitionAvailable(context: Context): Boolean =
                throw AssertionError("Default recognizer capability must not be queried")

            @JvmStatic
            @Implementation
            fun createSpeechRecognizer(context: Context): SpeechRecognizer =
                throw AssertionError("Default recognizer must never be constructed")
        }
    }

    @Test
    fun unavailableLocalRecognitionReturnsEmptyWithoutTouchingDefaultRecognizer() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("kq", Context.MODE_PRIVATE).edit().putBoolean("set_cloud_speech", true).commit()
        assertFalse(VoiceAnswers.isAvailable(app))
        assertEquals(VoiceAnswers.Status.NO_ON_DEVICE, VoiceAnswers.status(app))
        val callbacks = mutableListOf<List<String>>()
        VoiceAnswers(app).listen { callbacks.add(it) }
        assertEquals(listOf(emptyList<String>()), callbacks)
    }
}
