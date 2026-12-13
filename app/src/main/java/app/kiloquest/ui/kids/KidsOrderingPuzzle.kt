package app.kiloquest.ui.kids

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.kiloquest.R
import app.kiloquest.game.OrderingAnimal
import app.kiloquest.game.OrderingClue
import app.kiloquest.game.OrderingHint
import app.kiloquest.game.OrderingPuzzle
import app.kiloquest.game.OrderingPuzzles

/** Passengers can answer aloud to each other; the app never listens or records a score. */
@Composable
internal fun KidsOrderingPuzzle(
    style: KidsStyle, calm: Boolean, lookOut: String, modifier: Modifier, header: @Composable () -> Unit,
) {
    // All progress belongs to this open sheet only, never the active route or a paired device.
    var index by rememberSaveable { mutableStateOf(-1) }
    var paused by rememberSaveable { mutableStateOf(false) }
    var hinted by rememberSaveable { mutableStateOf(false) }
    var revealed by rememberSaveable { mutableStateOf(false) }
    val shownIndex = index
    val puzzle = OrderingPuzzles.all.getOrNull(shownIndex)
    val contentScroll = key(index) { rememberScrollState() }
    val calmScroll = rememberScrollState()
    val pauseScroll = rememberScrollState()
    fun openPuzzle(next: Int) {
        index = next
        hinted = false
        revealed = false
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(
                when {
                    calm -> calmScroll
                    paused -> pauseScroll
                    else -> contentScroll
                },
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            header()
            when {
                calm -> CalmCard(style, lookOut)
                paused -> Unit
                index < 0 -> {
                    Text(stringResource(R.string.kids_order_intro), style = kidsText(18), color = style.text)
                    LookoutButton(stringResource(R.string.kids_order_start), style, primary = true) { openPuzzle(0) }
                }
                puzzle == null -> {
                    Text(stringResource(R.string.kids_order_end), style = kidsText(18), color = style.text)
                    LookoutButton(stringResource(R.string.kids_order_restart), style) { openPuzzle(0) }
                }
                else -> key(index) {
                    OrderingPuzzleBody(style, puzzle, hinted, revealed,
                        showHint = { if (index == shownIndex && !paused) hinted = true },
                        showSolution = { if (index == shownIndex && !paused) revealed = true },
                        skip = { if (index == shownIndex && !paused) openPuzzle(shownIndex + 1) },
                    )
                }
            }
        }
        if (!calm) {
            LookoutButton(
                stringResource(if (paused) R.string.lookout_resume else R.string.lookout_pause),
                style, primary = paused,
            ) { paused = !paused }
        }
    }
}

@Composable
private fun OrderingPuzzleBody(
    style: KidsStyle,
    puzzle: OrderingPuzzle,
    hinted: Boolean,
    revealed: Boolean,
    showHint: () -> Unit,
    showSolution: () -> Unit,
    skip: () -> Unit,
) {
    val answer = remember(puzzle) { puzzle.solutions().singleOrNull()?.get(1) }
    if (answer == null) {
        // Fail closed on a malformed future bundled puzzle; never guess an answer.
        Text(stringResource(R.string.kids_order_unavailable), style = kidsText(18), color = style.text)
        LookoutButton(stringResource(R.string.lookout_skip), style, onClick = skip)
        return
    }
    val lines = puzzle.clues.map { clue ->
        when (clue) {
            is OrderingClue.Before -> stringResource(R.string.kids_order_before,
                stringResource(clue.earlier.label()), stringResource(clue.later.label()))
            is OrderingClue.Edge -> stringResource(
                if (clue.first) R.string.kids_order_first else R.string.kids_order_last,
                stringResource(clue.animal.label()),
            )
        }
    }
    val question = stringResource(R.string.kids_order_question)
    var speechUnavailable by remember { mutableStateOf(false) }
    val read = rememberLocalKidsReader(LocalConfiguration.current.locales[0])
    Text(question, Modifier.asHeading(), style = kidsText(style.questSp), color = style.text)
    lines.forEach { Text(it, style = kidsText(18), color = style.text) }
    LookoutButton(stringResource(R.string.kids_order_read), style, primary = true) {
        speechUnavailable = !read((lines + question).joinToString(" "))
    }
    if (speechUnavailable) Text(
        stringResource(R.string.kids_order_read_unavailable),
        Modifier.politeLive(), style = kidsText(16), color = style.text,
    )
    if (hinted) Text(stringResource(puzzle.hint.label()), style = kidsText(18), color = style.text)
    else LookoutButton(stringResource(R.string.kids_order_hint), style, onClick = showHint)
    if (revealed) Text(
        stringResource(R.string.kids_order_answer, stringResource(answer.label())),
        Modifier.asHeading(), style = kidsText(18), color = style.text,
    ) else LookoutButton(stringResource(R.string.kids_order_reveal), style, onClick = showSolution)
    LookoutButton(stringResource(if (revealed) R.string.kids_order_next else R.string.lookout_skip), style, onClick = skip)
}

@StringRes
private fun OrderingAnimal.label(): Int = when (this) {
    OrderingAnimal.FOX -> R.string.kids_order_fox
    OrderingAnimal.HEDGEHOG -> R.string.kids_order_hedgehog
    OrderingAnimal.HARE -> R.string.kids_order_hare
    OrderingAnimal.BEAR -> R.string.kids_order_bear
    OrderingAnimal.MOUSE -> R.string.kids_order_mouse
    OrderingAnimal.OWL -> R.string.kids_order_owl
    OrderingAnimal.FROG -> R.string.kids_order_frog
}

@StringRes
private fun OrderingHint.label(): Int = when (this) {
    OrderingHint.START_FROM_BACK -> R.string.kids_order_hint_back
    OrderingHint.START_FROM_FRONT -> R.string.kids_order_hint_front
    OrderingHint.LINK_THE_CLUES -> R.string.kids_order_hint_chain
}
