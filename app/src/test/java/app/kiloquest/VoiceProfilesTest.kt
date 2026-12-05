package app.kiloquest

import org.junit.Assert.*
import org.junit.Test

class VoiceProfilesTest {
    private val profiles = VoiceProfiles(
        VoiceProvider.ELEVENLABS, "https://voice.example.org/base", "private-proxy-token",
        "Voice123", "private-eleven-key", "calm and warm", "other note",
    )

    @Test fun elevenlabsIsDefaultButLegacySetupIsKept() {
        assertEquals(VoiceProvider.ELEVENLABS, VoiceProfiles.defaultProvider(null, "", ""))
        assertEquals(VoiceProvider.CUSTOM, VoiceProfiles.defaultProvider(null, "https://voice.example.org", ""))
        assertEquals(VoiceProvider.CUSTOM, VoiceProfiles.defaultProvider("", "", "legacy"))
        assertEquals(VoiceProvider.ELEVENLABS, VoiceProfiles.defaultProvider("ELEVENLABS", profiles.customUrl, profiles.customToken))
    }

    @Test fun onlyRequiredFieldsAreSentToElevenLabs() {
        val request = checkNotNull(profiles.request("Hauptstraße", "de"))
        assertEquals("https://api.elevenlabs.io/v1/text-to-speech/Voice123?output_format=mp3_44100_128", request.url)
        assertEquals("xi-api-key", request.header)
        assertEquals(profiles.elevenKey, request.secret)
        assertEquals(mapOf("text" to "Hauptstraße", "model_id" to "eleven_multilingual_v2"), request.fields)
        assertFalse(request.toString().contains(profiles.elevenKey))
        assertFalse(profiles.toString().contains(profiles.customToken))
    }

    @Test fun customRouteAndCredentialsStaySeparate() {
        val custom = profiles.copy(selected = VoiceProvider.CUSTOM)
        val r = checkNotNull(custom.request("Hauptstraße", "de"))
        assertEquals("https://voice.example.org/base/tts", r.url)
        assertEquals("X-Api-Token", r.header)
        assertEquals(custom.customToken, r.secret)
        assertEquals(mapOf("text" to "Hauptstraße", "lang" to "de"), r.fields)
        assertNotEquals(profiles.cacheScope(), custom.cacheScope())
    }

    @Test fun incompleteAndInvalidProfilesNeverCreateRequests() {
        assertNull(profiles.copy(elevenKey = "").request("Hauptstraße", "de"))
        assertNull(profiles.copy(elevenId = "bad/?id").request("Hauptstraße", "de"))
        assertNull(profiles.copy(elevenKey = "bad\r\nheader").request("Hauptstraße", "de"))
        assertNull(profiles.request("", "de"))
        assertNull(profiles.request("x".repeat(241), "de"))
        for (u in listOf("http://x.example", "https:///bad", "https://user@x.example", "https://x.example?q=1", "https://x.example#part")) {
            assertNull(VoiceProfiles.customEndpoint(u))
        }
    }

    @Test fun onlyDestinationAndCredentialsAffectConsent() {
        assertTrue(profiles.sameDestination(profiles.copy(elevenDescription = "new local note")))
        assertFalse(profiles.sameDestination(profiles.copy(elevenId = "DifferentVoice")))
        assertFalse(profiles.sameDestination(profiles.copy(elevenKey = "new-key")))
        assertFalse(profiles.sameDestination(profiles.copy(selected = VoiceProvider.CUSTOM)))
    }
}
