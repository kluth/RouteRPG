package app.kiloquest

import android.app.Application
import android.content.Context
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class VoiceConfigStoreTest {
    private val prefs get() = RuntimeEnvironment.getApplication().getSharedPreferences("voice-test", Context.MODE_PRIVATE)

    @Before fun init() {
        prefs.edit().clear().commit()
        prefs.edit().putString("voice_url", "https://voice.example.org")
            .putString("voice_token", "fake-only-for-tests").commit()
        prefs.edit().also { SettingsStore.putCloudVoice(it, true) }.commit()
        VoiceCloudConfig.load(prefs)
    }

    @Test fun changingProviderKeepsCustomDetailsButResetsConsent() {
        assertEquals(VoiceProvider.CUSTOM, VoiceCloudConfig.current.selected)
        assertTrue(SettingsStore.isCloudVoiceAllowed(prefs))
        assertEquals(VoiceSave.RECONSENT, VoiceCloudConfig.save(prefs, VoiceProvider.ELEVENLABS, "Voice123", "", "warm and calm"))
        VoiceCloudConfig.load(prefs)
        assertEquals(VoiceProvider.ELEVENLABS, VoiceCloudConfig.current.selected)
        assertEquals("https://voice.example.org", VoiceCloudConfig.current.customUrl)
        assertEquals("fake-only-for-tests", VoiceCloudConfig.current.customToken)
        assertEquals("warm and calm", VoiceCloudConfig.current.elevenDescription)
        assertFalse(VoiceCloudConfig.current.configured)
        assertFalse(SettingsStore.isCloudVoiceAllowed(prefs))
    }

    @Test fun localDescriptionDoesNotChangeDestinationOrConsent() {
        assertEquals(VoiceSave.SAVED, VoiceCloudConfig.save(prefs, VoiceProvider.CUSTOM, "https://voice.example.org", "", "deep and clear"))
        VoiceCloudConfig.load(prefs)
        assertEquals("deep and clear", VoiceCloudConfig.current.customDescription)
        assertTrue(SettingsStore.isCloudVoiceAllowed(prefs))
    }

    @Test fun movingCustomServerCannotReusePriorToken() {
        assertEquals(VoiceSave.RECONSENT, VoiceCloudConfig.save(prefs, VoiceProvider.CUSTOM, "https://new.example.org", "", "local"))
        assertEquals("", VoiceCloudConfig.current.customToken)
        assertFalse(VoiceCloudConfig.current.configured)
        assertFalse(SettingsStore.isCloudVoiceAllowed(prefs))
    }
}
