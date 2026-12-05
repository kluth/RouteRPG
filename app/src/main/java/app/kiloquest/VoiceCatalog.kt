package app.kiloquest

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal data class CatalogVoice(val id: String, val name: String, val traits: List<String>, val germanVerified: Boolean)
internal data class CatalogPage(val voices: List<CatalogVoice>, val next: String?)
internal enum class CatalogError { KEY, AUTH, RATE, NETWORK }
internal sealed interface CatalogResult {
    data class Ok(val page: CatalogPage) : CatalogResult
    data class Error(val reason: CatalogError) : CatalogResult
}

internal object VoiceCatalog {
    private const val LIMIT = 2 * 1024 * 1024

    fun url(cursor: String?): String =
        "https://api.elevenlabs.io/v2/voices?page_size=35&sort=name&sort_direction=asc&include_total_count=false" +
            (cursor?.let { "&next_page_token=" + URLEncoder.encode(it, "UTF-8") } ?: "")

    suspend fun fetch(key: String, cursor: String?): CatalogResult = withContext(Dispatchers.IO) {
        if (!FamilyVoicePolicy.allowCloud) return@withContext CatalogResult.Error(CatalogError.NETWORK)
        if (!VoiceProfiles.usableSecret(key)) return@withContext CatalogResult.Error(CatalogError.KEY)
        try {
            val c = URI(url(cursor)).toURL().openConnection() as HttpURLConnection
            try {
                c.instanceFollowRedirects = false
                c.requestMethod = "GET"
                c.connectTimeout = 8_000
                c.readTimeout = 10_000
                c.setRequestProperty("Accept", "application/json")
                c.setRequestProperty("xi-api-key", key)
                when (c.responseCode) {
                    200 -> {
                        val bytes = c.inputStream.use { input ->
                            val out = ByteArrayOutputStream()
                            val buf = ByteArray(8192)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                check(out.size() + n <= LIMIT)
                                out.write(buf, 0, n)
                            }
                            out.toByteArray()
                        }
                        CatalogResult.Ok(parse(bytes.toString(Charsets.UTF_8)))
                    }
                    401, 403 -> CatalogResult.Error(CatalogError.AUTH)
                    429 -> CatalogResult.Error(CatalogError.RATE)
                    else -> CatalogResult.Error(CatalogError.NETWORK)
                }
            } finally { c.disconnect() }
        } catch (x: CancellationException) {
            throw x
        } catch (_: Exception) {
            CatalogResult.Error(CatalogError.NETWORK)
        }
    }

    private val controls = Regex("[\\p{Cc}\\p{Cf}]")
    private fun clean(raw: String, size: Int) = raw.replace(controls, "").trim().take(size)
    private val markers = listOf("warm", "calm", "soft", "clear", "bright", "upbeat", "deep", "raspy", "expressive", "formal")
    fun parse(body: String): CatalogPage {
        val root = JSONObject(body)
        val array = root.getJSONArray("voices")
        check(array.length() <= 300)
        val list = linkedMapOf<String, CatalogVoice>()
        for (i in 0 until array.length()) {
            val v = array.optJSONObject(i) ?: continue
            val id = v.optString("voice_id", "")
            if (!VoiceProfiles.validVoiceId(id) || id in list) continue
            val name = clean(v.optString("name", ""), 120).ifBlank { id }
            val labels = v.optJSONObject("labels")
            // Free-form profile text is never shown or executed; use only known tonal tags.
            val metadata = listOf("descriptive", "tone", "style", "use_case").joinToString(" ") { labels?.optString(it, "").orEmpty() }
                .lowercase(Locale.ROOT).take(800)
            val traits = markers.filter { Regex("\\b$it\\b").containsMatchIn(metadata) }
            val langs = v.optJSONArray("verified_languages")
            val german = (0 until (langs?.length() ?: 0)).any { idx ->
                val row = langs?.optJSONObject(idx)
                row?.optString("language", "") == "de" && row.optString("model_id", "") == "eleven_multilingual_v2"
            }
            list[id] = CatalogVoice(id, name, traits, german)
        }
        val hasMore = root.getBoolean("has_more")
        val next = if (!hasMore) null else root.getString("next_page_token").also {
            check(it.isNotBlank() && it.length <= 2048 && !controls.containsMatchIn(it))
        }
        return CatalogPage(list.values.toList(), next)
    }

    fun matches(v: CatalogVoice, query: String): Boolean {
        val q = query.trim()
        return q.isEmpty() || v.name.contains(q, ignoreCase = true) || v.id.contains(q, ignoreCase = true)
    }

    fun description(v: CatalogVoice, german: Boolean): String {
        editorial[v.id]?.let { return if (german) it.first else it.second }
        val words = v.traits.mapNotNull { tags[it] }.take(3).map { if (german) it.first else it.second }
        return if (words.isEmpty()) {
            if (german) "Für diese Stimme fehlen verlässliche Klangmerkmale." else "This voice has no reliable tone information."
        } else if (german) {
            "Mein Eindruck aus den Profilmerkmalen: ${words.joinToString(", ")}."
        } else "My reading of the profile: ${words.joinToString(", ")}."
    }

    private val tags = mapOf(
        "warm" to ("warm" to "warm"), "calm" to ("ruhig" to "calm"), "soft" to ("sanft" to "soft"),
        "clear" to ("klar" to "clear"), "bright" to ("hell" to "bright"), "upbeat" to ("lebhaft" to "upbeat"),
        "deep" to ("tief" to "deep"), "raspy" to ("rau" to "raspy"), "expressive" to ("ausdrucksvoll" to "expressive"),
        "formal" to ("förmlich" to "formal"),
    )

    // Original editorial wording, based on the published ElevenLabs Infinity profiles, not listening tests.
    private val editorial = mapOf(
        "gOupLcAkjEnguROwi4oS" to ("Warm und bodenständig. Mein Vorschlag für eine längere Reisegeschichte." to "Warm and grounded. I'd try it for a longer travel story."),
        "OZ0L6eISlOejga3XjDFt" to ("Sanft und zugewandt. Meine erste Wahl für ruhige Ansagen." to "Soft and reassuring. My first pick for calm directions."),
        "WQP7cQUF5aAS6Axh5yaa" to ("Klar und professionell. Passt für mich zu kurzen Erklärstücken." to "Clear and professional. I'd use it for short explainers."),
        "jSuBIjxMKhqIfb0wCK1F" to ("Gelassen, mit trockenem australischem Ton. Eher für beiläufige Hinweise." to "Calm with a dry Australian delivery. I'd try it for low-key prompts."),
        "6WwXjDDEMyNmFG95zycZ" to ("Tiefer Bariton mit britischer Färbung. Mein Kandidat für kurze, deutliche Hinweise." to "A deep baritone with British coloring. My pick for short, clear prompts."),
        "fs2OqxduwXgp9foh2xjK" to ("Rau und verschmitzt. Für mich eher eine Figur als eine Navigationsstimme." to "Husky and sly. I'd cast it as a character rather than a navigator."),
        "dvbL7qkNGZY1IqPGZAjM" to ("Lebhaft und modern. Mein Vorschlag für kurze Reisegeschichten." to "Bright and contemporary. I'd pick it for short travel stories."),
        "10NkTYmU7tSz3Kkl3Lex" to ("Eine Rolle mit Abenteuercharakter. Für mich eher ein Rätselerzähler." to "An adventurous character. I'd use it to narrate a riddle."),
        "ktkP7Nsj67dw2zcplQYt" to ("Hell und sachlich. Ich würde sie für knappe Streckeninfos testen." to "Bright and matter-of-fact. I'd try it for quick route facts."),
        "BFd5oBc2DDna33pSi4Gf" to ("Souveräner Moderationston. Für mich eine Option für formelle Infos." to "A composed presenter. I'd use it for more formal information."),
        "QtY3JBOUKEB5xzrRfOKc" to ("Ungezwungen und nahbar. Könnte gut zu freundlichen Pausenhinweisen passen." to "Casual and approachable. I'd try it for friendly break reminders."),
        "7QN34D2r3hCNwbOYIeK0" to ("Locker und unaufgeregt. Für mich passend zu kurzen Alltagsansagen." to "Easygoing and understated. I'd use it for short everyday prompts."),
        "g7LVvkPWALzPxOQbF6OE" to ("Lebendig und natürlich. Mein Vorschlag für spielerische Aufgaben." to "Lively and natural. I'd pick it for playful challenges."),
        "l7kNoIfnJKPg7779LI2t" to ("Ungekünstelt und hilfsbereit. Könnte ein guter Allrounder für Ansagen sein." to "Natural and helpful. It could be a good all-rounder for prompts."),
        "AaOhDHYJ1XLZk74lXhdE" to ("Als verlässlicher Begleiter angelegt. Ich würde sie für längere Hinweise testen." to "Profiled as a dependable guide. I'd try it for longer prompts."),
        "8dEUmyPMdDdK91vboYih" to ("Auf ruhige Erzählmomente zugeschnitten. Für mich eher Hörserie als Abbiegehinweis." to "Suited to quieter storytelling. I'd pick it for an audio series rather than turn prompts."),
        "fnYMz3F5gMEDGMWcH1ex" to ("Artikulierter Nachrichtenton. Ein Kandidat für kurze, sachliche Streckeninfos." to "An articulate presenter. A candidate for short, factual route updates."),
        "22N9cF8z0o7y23njdyaY" to ("Atmosphärischer Erzählstil. Mein Vorschlag für Ortsgeschichten zum Zuhören." to "Atmospheric storytelling. I'd use it for stories about places."),
        "FrS6cKLB1wg4WYgPa9GW" to ("Wirkt im Profil wie ein erfahrener Mentor. Für mich eher Erklärer als Spielstimme." to "Profiled as a seasoned mentor. I'd use it for explanations rather than games."),
    )
}
