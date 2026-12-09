package app.kiloquest

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import app.kiloquest.nav.VoicePack
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.security.KeyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal enum class VoiceProvider { ELEVENLABS, CUSTOM }

internal data class VoiceProfiles(
    val selected: VoiceProvider,
    val customUrl: String,
    val customToken: String,
    val elevenId: String,
    val elevenKey: String,
    val elevenDescription: String,
    val customDescription: String,
) {
    override fun toString() = "VoiceProfiles(selected=$selected)"
    val configured: Boolean
        get() = when (selected) {
            VoiceProvider.ELEVENLABS -> validVoiceId(elevenId) && usableSecret(elevenKey)
            VoiceProvider.CUSTOM -> customEndpoint(customUrl) != null && usableSecret(customToken)
        }

    fun request(text: String, lang: String): VoiceRequest? {
        if (!configured || text.isBlank() || text.length > 240) return null
        return when (selected) {
            VoiceProvider.ELEVENLABS -> VoiceRequest(
                "https://api.elevenlabs.io/v1/text-to-speech/$elevenId?output_format=mp3_44100_128",
                "xi-api-key", elevenKey, mapOf("text" to text, "model_id" to "eleven_multilingual_v2"),
            )
            VoiceProvider.CUSTOM -> VoiceRequest(
                customEndpoint(customUrl) ?: return null,
                "X-Api-Token", customToken, mapOf("text" to text, "lang" to lang),
            )
        }
    }

    fun sameDestination(other: VoiceProfiles): Boolean = selected == other.selected && when (selected) {
        VoiceProvider.ELEVENLABS -> elevenId == other.elevenId && elevenKey == other.elevenKey
        VoiceProvider.CUSTOM -> customUrl == other.customUrl && customToken == other.customToken
    }

    fun cacheScope() = when (selected) {
        VoiceProvider.ELEVENLABS -> "eleven-${VoicePack.nameHash(elevenId)}"
        VoiceProvider.CUSTOM -> "custom-${VoicePack.nameHash(customUrl)}"
    }

    companion object {
        fun defaultProvider(stored: String?, url: String, token: String): VoiceProvider =
            VoiceProvider.entries.firstOrNull { it.name == stored }
                ?: if (url.isNotBlank() || token.isNotBlank()) VoiceProvider.CUSTOM else VoiceProvider.ELEVENLABS

        fun validVoiceId(value: String) = value.matches(Regex("[A-Za-z0-9_-]{1,120}"))
        fun usableSecret(value: String) = value.isNotBlank() && value.length <= 2048 &&
            value.all { it in '!'..'~' }

        fun customEndpoint(value: String): String? = runCatching {
            val url = URI(value)
            if (!url.scheme.equals("https", ignoreCase = true) || url.host.isNullOrBlank() ||
                url.rawUserInfo != null || url.rawQuery != null || url.rawFragment != null ||
                url.port !in -1..65535 || url.port == 0) null
            else url.toASCIIString().trimEnd('/') + "/tts"
        }.getOrNull()
    }
}

internal data class VoiceRequest(val url: String, val header: String, val secret: String, val fields: Map<String, String>) {
    override fun toString() = "VoiceRequest(header=$header)"
}

internal enum class VoiceSave { SAVED, RECONSENT, INVALID, KEY_UNAVAILABLE }

internal object VoiceCloudConfig {
    private const val PROVIDER = "voice_provider"
    private const val URL = "voice_url"
    private const val TOKEN = "voice_token"
    private const val ID = "voice_eleven_id"
    private const val KEY = "voice_eleven_protected_key"
    private const val E_DESC = "voice_eleven_description"
    private const val C_DESC = "voice_custom_description"
    private val savedProfiles = MutableStateFlow(VoiceProfiles(VoiceProvider.ELEVENLABS, "", "", "", "", "", ""))
    val profiles = savedProfiles.asStateFlow()
    val current get() = savedProfiles.value
    val configured get() = current.configured

    fun load(p: SharedPreferences) {
        fun get(k: String) = p.getString(k, "").orEmpty()
        savedProfiles.value = VoiceProfiles(
            VoiceProfiles.defaultProvider(get(PROVIDER), get(URL), get(TOKEN)),
            get(URL), get(TOKEN), get(ID), VoiceKey.open(get(KEY)), get(E_DESC), get(C_DESC),
        )
    }

    fun save(p: SharedPreferences, provider: VoiceProvider, address: String, secretInput: String, description: String): VoiceSave {
        val old = current
        val input = secretInput.trim()
        if (input.isNotEmpty() && !VoiceProfiles.usableSecret(input)) return VoiceSave.INVALID
        val value = address.trim()
        val desc = description.trim().take(240)
        val next = when (provider) {
            VoiceProvider.ELEVENLABS -> {
                if (value.isNotEmpty() && !VoiceProfiles.validVoiceId(value)) return VoiceSave.INVALID
                old.copy(selected = provider, elevenId = value, elevenKey = input.ifBlank { old.elevenKey }, elevenDescription = desc)
            }
            VoiceProvider.CUSTOM -> {
                if (value.isNotEmpty() && VoiceProfiles.customEndpoint(value) == null) return VoiceSave.INVALID
                // A credential associated with a previous server must not silently go to a new host.
                val kept = if (old.customUrl.trimEnd('/') == value.trimEnd('/')) old.customToken else ""
                old.copy(selected = provider, customUrl = value, customToken = input.ifBlank { kept }, customDescription = desc)
            }
        }
        val e = p.edit().putString(PROVIDER, provider.name)
        if (provider == VoiceProvider.ELEVENLABS) {
            e.putString(ID, next.elevenId).putString(E_DESC, desc)
            if (input.isNotEmpty()) e.putString(KEY, VoiceKey.seal(input) ?: return VoiceSave.KEY_UNAVAILABLE)
        } else {
            e.putString(URL, next.customUrl).putString(TOKEN, next.customToken).putString(C_DESC, desc)
        }
        val changed = !old.sameDestination(next)
        if (changed) {
            // Gate persisted consent in the same preference transaction as the provider.
            SettingsStore.putCloudVoice(e, false)
        }
        e.apply()
        savedProfiles.value = next
        return if (changed) VoiceSave.RECONSENT else VoiceSave.SAVED
    }
}

/** Personal ElevenLabs key encrypted at rest; the legacy user-owned proxy remains compatible. */
private object VoiceKey {
    private const val ALIAS = "kiloquest.voice.elevenlabs.v1"

    private fun key(create: Boolean): SecretKey? = synchronized(this) {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey) ?: if (!create) null else
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build())
            }.generateKey()
    }

    fun seal(value: String): String? = runCatching {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, checkNotNull(key(true)))
        require(c.iv.size == 12)
        Base64.encodeToString(c.iv + c.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }.getOrNull()

    fun open(value: String): String = if (value.isBlank()) "" else runCatching {
        val bytes = Base64.decode(value, Base64.NO_WRAP)
        require(bytes.size in 29..4096)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, checkNotNull(key(false)), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        c.doFinal(bytes, 12, bytes.size - 12).toString(Charsets.UTF_8)
    }.getOrDefault("")
}

/** Only configured, opted-in street name requests reach the selected provider. */
internal object VoiceCloud {
    private const val MAX_AUDIO = 2 * 1024 * 1024
    suspend fun fetchName(profile: VoiceProfiles, lang: String, text: String, stillAllowed: () -> Boolean): ByteArray? = withContext(Dispatchers.IO) {
        if (!FamilyVoicePolicy.allowCloud || !stillAllowed() || !VoiceCloudConfig.current.sameDestination(profile)) return@withContext null
        val request = profile.request(text, lang) ?: return@withContext null
        runCatching {
            val c = URI(request.url).toURL().openConnection() as HttpURLConnection
            try {
                c.instanceFollowRedirects = false
                c.requestMethod = "POST"
                c.connectTimeout = 10_000
                c.readTimeout = 30_000
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.setRequestProperty("Accept", "audio/mpeg")
                c.setRequestProperty(request.header, request.secret)
                c.outputStream.use { it.write(JSONObject(request.fields).toString().toByteArray(Charsets.UTF_8)) }
                if (c.responseCode != 200 || c.contentLength > MAX_AUDIO) null
                else c.inputStream.use { input ->
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    var n = input.read(buffer)
                    while (n > 0) {
                        if (out.size() + n > MAX_AUDIO) return@use null
                        out.write(buffer, 0, n)
                        n = input.read(buffer)
                    }
                    out.toByteArray().takeIf { it.size > 1000 }
                }
            } finally {
                c.disconnect()
            }
        }.getOrNull()
    }
}

/** Separate caches keep a previous voice out of the selected provider's playback. */
internal class NameClips(private val ctx: Context, private val profile: VoiceProfiles) {
    fun file(lang: String, text: String) =
        File(ctx.filesDir, "voice_cache/${profile.cacheScope()}/$lang/${VoicePack.nameHash(text)}.mp3")
    fun has(lang: String, text: String) = file(lang, text).length() > 0
    fun save(lang: String, text: String, bytes: ByteArray) {
        val f = file(lang, text)
        f.parentFile?.mkdirs()
        val tmp = File.createTempFile("clip-", ".tmp", f.parentFile)
        try { tmp.writeBytes(bytes); tmp.renameTo(f) } finally { tmp.delete() }
    }
}
