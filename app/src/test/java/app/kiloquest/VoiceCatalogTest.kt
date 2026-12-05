package app.kiloquest

import android.app.Application
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class VoiceCatalogTest {
    @Test fun lookupUsesFixedHostAndEscapesNextPageToken() {
        assertTrue(VoiceCatalog.url(null).startsWith("https://api.elevenlabs.io/v2/voices?"))
        assertTrue(VoiceCatalog.url("abc&foo=/").endsWith("next_page_token=abc%26foo%3D%2F"))
    }

    @Test fun knownProfilesAreDescribedOnlyWhenReturnedForTheAccount() {
        val noMatch = VoiceCatalog.parse("""{"voices":[],"has_more":false}""")
        assertTrue(noMatch.voices.isEmpty())
        val page = VoiceCatalog.parse("""{"voices":[
          {"voice_id":"OZ0L6eISlOejga3XjDFt","name":"Talia"},
          {"voice_id":"OZ0L6eISlOejga3XjDFt","name":"Duplicate"},
          {"voice_id":"bad/route","name":"not included"}],
         "has_more":true,"next_page_token":"next"}""")
        assertEquals(1, page.voices.size)
        assertEquals("next", page.next)
        assertTrue(VoiceCatalog.description(page.voices.single(), true).startsWith("Sanft und zugewandt"))
        assertTrue(VoiceCatalog.matches(page.voices.single(), "talia"))
        assertTrue(VoiceCatalog.matches(page.voices.single(), "JGA3"))
    }

    @Test fun localDescriptionUsesOnlyKnownTraitsAndDoesNotInventAudio() {
        val page = VoiceCatalog.parse("""{"voices":[
          {"voice_id":"voice_one","name":"New","description":"Untrusted free text",
           "labels":{"descriptive":"warm, clear","extra":"never forwarded"},
           "verified_languages":[{"language":"de","model_id":"eleven_multilingual_v2"}]},
          {"voice_id":"voice_two","name":"Other","labels":{"language":"de"}}],"has_more":false}""")
        val first = page.voices.first()
        assertTrue(first.germanVerified)
        assertEquals("Mein Eindruck aus den Profilmerkmalen: warm, klar.", VoiceCatalog.description(first,true))
        val second = page.voices.last()
        assertFalse(second.germanVerified)
        assertTrue(VoiceCatalog.description(second,true).contains("fehlen verlässliche"))
    }

    @Test fun incompleteOrInvalidPaginationFailsInsteadOfPretendingComplete() {
        assertTrue(runCatching { VoiceCatalog.parse("""{"voices":[],"has_more":true}""") }.isFailure)
        assertTrue(runCatching { VoiceCatalog.parse("""{"unrecognized":[]}""") }.isFailure)
        assertNull(VoiceCatalog.parse("""{"voices":[],"has_more":false,"next_page_token":"irrelevant"}""").next)
    }
}
