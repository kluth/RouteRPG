package app.kiloquest.ui.kids

import android.speech.tts.TextToSpeech
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.kiloquest.R
import app.kiloquest.game.AgeBand
import app.kiloquest.speakLocal
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

internal enum class OralGame(val section: String, @StringRes val title: Int, @StringRes val intro: Int, @StringRes val choose: Int) {
    STORY("window_story", R.string.oral_story, R.string.oral_story_intro, R.string.oral_skip),
    DUO("duo_observe", R.string.oral_duo, R.string.oral_duo_intro, R.string.oral_skip),
    CHAIN("manual_chain", R.string.oral_chain, R.string.oral_chain_intro, R.string.oral_chain_choose),
}

internal data class OralCard(
    @StringRes val label: Int, @StringRes val content: Int,
    @StringRes val extra: Int = 0, val age: AgeBand? = null,
    @StringRes val exampleWord: Int = 0,
)

internal fun oralCards(game: OralGame, age: AgeBand): List<OralCard> = when (game) {
    OralGame.STORY -> listOf(
        OralCard(R.string.oral_dragon, R.string.oral_dragon_text, age = AgeBand.MINI),
        OralCard(R.string.oral_hat, R.string.oral_hat_text, age = AgeBand.MINI),
        OralCard(R.string.oral_bridge_keeper, R.string.oral_bridge_keeper_text, age = AgeBand.EXPLORER),
        OralCard(R.string.oral_clock, R.string.oral_clock_text, age = AgeBand.EXPLORER),
        OralCard(R.string.oral_cloud_post, R.string.oral_cloud_post_text, age = AgeBand.PRO),
        OralCard(R.string.oral_map_window, R.string.oral_map_window_text, age = AgeBand.PRO),
    ).filter { it.age == age }
    OralGame.DUO -> listOf(
        OralCard(R.string.oral_duo_bridge, R.string.oral_duo_bridge_text, R.string.oral_duo_bridge_extra),
        OralCard(R.string.oral_duo_tree, R.string.oral_duo_tree_text, R.string.oral_duo_tree_extra),
        OralCard(R.string.oral_duo_roof, R.string.oral_duo_roof_text, R.string.oral_duo_roof_extra),
    )
    OralGame.CHAIN -> listOf(
        OralCard(R.string.oral_bus, R.string.oral_bus, exampleWord = R.string.oral_bus_next),
        OralCard(R.string.oral_moon, R.string.oral_moon, exampleWord = R.string.oral_moon_next),
        OralCard(R.string.oral_kite, R.string.oral_kite, exampleWord = R.string.oral_kite_next),
    )
}

/** Entirely local cards: no controller, recorder, timer, route, score or pairing inputs. */
@Composable
internal fun KidsOralCards(
    game: OralGame, style: KidsStyle, calm: Boolean,
    modifier: Modifier, header: @Composable () -> Unit, calmContent: @Composable () -> Unit,
) {
    val catalog = oralCards(game, style.band)
    var selected by rememberSaveable(game.section) { mutableIntStateOf(0) }
    var paused by rememberSaveable(game.section) { mutableStateOf(false) }
    var showExtra by rememberSaveable(game.section) { mutableStateOf(false) }
    val card = catalog.firstOrNull { it.label == selected }
    val scroll = key(game, card) { rememberScrollState() }
    val calmScroll = rememberScrollState()
    val pausedScroll = rememberScrollState()
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(
                if (calm) calmScroll else if (paused) pausedScroll else scroll,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            header()
            when {
                calm -> calmContent()
                paused -> Unit
                card == null -> {
                    Text(stringResource(game.intro), style = kidsText(18), color = style.text)
                    catalog.forEach { option ->
                        OralButton(stringResource(option.label), style) {
                            selected = option.label
                            showExtra = false
                        }
                    }
                }
                else -> key(card) {
                    val locale = LocalConfiguration.current.locales[0]
                    val read = rememberOralReader(locale)
                    var unavailable by remember { mutableStateOf(false) }
                    val label = stringResource(card.label)
                    val content = stringResource(card.content)
                    val chain = if (card.exampleWord != 0) {
                        val next = stringResource(card.exampleWord)
                        stringResource(R.string.oral_chain_example, content, content.last().uppercaseChar().toString(), next)
                    } else null
                    val extra = if (showExtra && card.extra != 0) stringResource(card.extra) else null
                    Text(label, Modifier.asHeading(), style = kidsText(style.questSp), color = style.text)
                    if (chain != null) OralText(chain, style)
                    else OralText(content, style)
                    val turns = if (game == OralGame.STORY) stringResource(R.string.oral_story_turns) else null
                    if (turns != null) OralText(turns, style)
                    OralButton(stringResource(R.string.oral_read), style, primary = true) {
                        unavailable = !read(chain ?: if (turns == null) content else "$content $turns")
                    }
                    if (card.extra != 0) {
                        if (extra == null) {
                            OralButton(stringResource(R.string.oral_duo_show_extra), style) { showExtra = true }
                        } else {
                            OralText(extra, style)
                            OralButton(stringResource(R.string.oral_duo_read_extra), style) {
                                unavailable = !read(extra)
                            }
                        }
                    }
                    if (unavailable) Text(stringResource(R.string.oral_read_unavailable),
                        Modifier.politeLive(), style = kidsText(16), color = style.text)
                    OralButton(stringResource(game.choose), style) {
                        selected = 0
                        showExtra = false
                    }
                }
            }
        }
        if (!calm) OralButton(
            stringResource(if (paused) R.string.oral_resume else R.string.oral_pause),
            style, primary = paused,
        ) { paused = !paused }
    }
}

@Composable
private fun OralText(value: String, style: KidsStyle) {
    Text(value, style = kidsText(18), color = style.text)
}


/** Same quiet full-width control as the reviewed oral flow, independent of Lookout and its artwork. */
@Composable
internal fun OralButton(label: String, style: KidsStyle, primary: Boolean = false, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        modifier = Modifier.fillMaxWidth().heightIn(min = style.buttonHeight)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
        color = if (primary) style.accent else style.container,
        contentColor = if (primary) style.onAccent else style.text,
        shape = RoundedCornerShape(28.dp),
    ) {
        Text(label, Modifier.padding(horizontal = 18.dp, vertical = 13.dp),
            style = kidsText((style.questSp - 2).coerceAtLeast(18)))
    }
}

/** Scoped to the selected card. Pause, replacement, calm screen and exits shut this engine down. */
@Composable
private fun rememberOralReader(locale: Locale): (String) -> Boolean {
    val context = LocalContext.current
    val holder = remember(context, locale) { arrayOfNulls<TextToSpeech>(1) }
    val ready = remember(context, locale) { AtomicBoolean(false) }
    DisposableEffect(context, locale) {
        holder[0] = TextToSpeech(context) { ready.set(it == TextToSpeech.SUCCESS) }
        onDispose { holder[0]?.stop(); holder[0]?.shutdown(); holder[0] = null; ready.set(false) }
    }
    return { text ->
        ready.get() && holder[0]?.speakLocal(text, TextToSpeech.QUEUE_FLUSH, "kq-kids-read", locale) == TextToSpeech.SUCCESS
    }
}
