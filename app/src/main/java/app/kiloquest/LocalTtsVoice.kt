package app.kiloquest

import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.util.Locale

/** First family release: do not contact configured voice providers or use downloaded provider clips. */
internal object FamilyVoicePolicy {
    const val allowCloud = false
}

internal fun selectLocalVoice(voices: Collection<Voice>, locale: Locale): Voice? = voices.asSequence()
    .filter { !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features }
    .filter { it.locale.language.equals(locale.language, ignoreCase = true) }
    .sortedWith(compareByDescending<Voice> { it.locale == locale }.thenByDescending { it.quality }
        .thenBy { it.latency }.thenBy { it.name })
    .firstOrNull()

/** Never fall back to the engine's default voice: it could require a network connection. */
internal fun TextToSpeech.speakLocal(
    text: String,
    queue: Int,
    utteranceId: String,
    locale: Locale = Locale.getDefault(),
): Int = try {
    val selected = selectLocalVoice(voices.orEmpty(), locale)
    if (selected == null || setVoice(selected) != TextToSpeech.SUCCESS ||
        voice?.let { it.name == selected.name && !it.isNetworkConnectionRequired } != true
    ) TextToSpeech.ERROR else speak(text, queue, null, utteranceId)
} catch (_: RuntimeException) {
    TextToSpeech.ERROR
}
