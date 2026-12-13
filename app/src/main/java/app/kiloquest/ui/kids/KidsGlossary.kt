package app.kiloquest.ui.kids

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kiloquest.R
import java.text.Normalizer
import java.util.Locale

internal enum class GlossaryTopic(@StringRes val title: Int) {
    ALL(R.string.kids_glossary_all_topics),
    ENERGY(R.string.kids_glossary_energy),
    WATER(R.string.kids_glossary_water),
    ANIMALS(R.string.kids_glossary_animals),
}

internal enum class GlossaryTerm(
    val topic: GlossaryTopic,
    @StringRes val title: Int,
    @StringRes val explanation: Int,
    @StringRes val searchAliases: Int,
) {
    WIND(GlossaryTopic.ENERGY, R.string.kids_glossary_wind, R.string.kids_glossary_wind_text, R.string.kids_glossary_wind_search),
    LOCK(GlossaryTopic.WATER, R.string.kids_glossary_lock, R.string.kids_glossary_lock_text, R.string.kids_glossary_lock_search),
    BRIDGE(GlossaryTopic.ANIMALS, R.string.kids_glossary_bridge, R.string.kids_glossary_bridge_text, R.string.kids_glossary_bridge_search),
}

private const val SEARCH_LIMIT = 80
private val diacritics = Regex("\\p{M}+")
private val wordBreak = Regex("[^\\p{L}\\p{N}]+")
private fun normalizeSearch(text: String): String =
    Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(diacritics, "").replace(wordBreak, " ").trim()

internal fun glossaryMatches(query: String, catalogWords: String): Boolean {
    val tokens = normalizeSearch(query.take(SEARCH_LIMIT))
    if (tokens.isEmpty()) return query.isBlank()
    val words = normalizeSearch(catalogWords)
    return tokens.split(' ').all { it in words }
}

/** A handset-local, bundled reference with no route, provider, quest or Bluetooth bindings. */
@Composable
internal fun KidsGlossary(
    style: KidsStyle, calm: Boolean, lookOut: String, modifier: Modifier, header: @Composable () -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf<GlossaryTerm?>(null) }
    var topic by rememberSaveable { mutableStateOf(GlossaryTopic.ALL) }
    var choosingTopic by rememberSaveable { mutableStateOf(false) }
    var paused by rememberSaveable { mutableStateOf(false) }
    // Typed search is session-local, not serialized. Pausing hides the entire content subtree.
    var query by remember { mutableStateOf("") }
    val browseScroll = rememberScrollState()
    val detailScroll = key(selected) { rememberScrollState() }
    val calmScroll = rememberScrollState()
    val pauseScroll = rememberScrollState()
    val detail = selected
    val focus = LocalFocusManager.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(
                when {
                    calm -> calmScroll
                    paused -> pauseScroll
                    detail != null -> detailScroll
                    else -> browseScroll
                },
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            header()
            when {
                calm -> CalmCard(style, lookOut)
                paused -> Unit
                detail != null -> key(detail) {
                    var notSpoken by remember { mutableStateOf(false) }
                    val locale = LocalConfiguration.current.locales[0]
                    val read = rememberLocalKidsReader(locale)
                    val title = stringResource(detail.title)
                    val explanation = stringResource(detail.explanation)
                    Text(title, Modifier.asHeading(), style = kidsText(style.questSp), color = style.text)
                    Text(explanation, style = kidsText(18), color = style.text)
                    LookoutButton(stringResource(R.string.kids_glossary_read), style, primary = true) {
                        notSpoken = !read("$title. $explanation")
                    }
                    if (notSpoken) Text(
                        stringResource(R.string.kids_glossary_read_unavailable),
                        Modifier.politeLive(), style = kidsText(16), color = style.text,
                    )
                    LookoutButton(stringResource(R.string.kids_glossary_terms), style) { selected = null }
                }
                else -> {
                    Text(stringResource(R.string.kids_glossary_intro), style = kidsText(16), color = style.text)
                    val searchLabel = stringResource(R.string.kids_glossary_search)
                    Surface(shape = RoundedCornerShape(20.dp), color = style.container) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            // A static label avoids a floating-label transition on focus.
                            Text(searchLabel, Modifier.clearAndSetSemantics { }, style = kidsText(16), color = style.text)
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it.take(SEARCH_LIMIT) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .semantics { contentDescription = searchLabel }
                                    .padding(vertical = 8.dp),
                                textStyle = kidsText(18).copy(color = style.text),
                                cursorBrush = SolidColor(style.text),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                            )
                        }
                    }
                    val topicTitle = stringResource(topic.title)
                    if (choosingTopic) {
                        Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlossaryTopic.entries.forEach { option ->
                                LookoutButton(
                                    stringResource(option.title), style,
                                    primary = option == topic, selection = option == topic,
                                ) {
                                    topic = option
                                    choosingTopic = false
                                }
                            }
                        }
                    } else {
                        LookoutButton(
                            stringResource(R.string.kids_glossary_topics, topicTitle), style,
                        ) {
                            focus.clearFocus()
                            choosingTopic = true
                        }
                    }
                    val results = GlossaryTerm.entries.filter {
                        (topic == GlossaryTopic.ALL || it.topic == topic) &&
                            glossaryMatches(query, "${stringResource(it.title)} ${stringResource(it.searchAliases)}")
                    }
                    if (results.isEmpty()) {
                        Text(stringResource(R.string.kids_glossary_empty), style = kidsText(18), color = style.text)
                    }
                    results.forEach {
                        LookoutButton(stringResource(it.title), style) {
                            focus.clearFocus()
                            selected = it
                        }
                    }
                }
            }
        }
        if (!calm) {
            LookoutButton(
                stringResource(if (paused) R.string.lookout_resume else R.string.lookout_pause),
                style, primary = paused,
            ) {
                focus.clearFocus()
                paused = !paused
            }
        }
    }
}
