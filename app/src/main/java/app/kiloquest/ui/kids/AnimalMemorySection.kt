package app.kiloquest.ui.kids

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import app.kiloquest.R
import app.kiloquest.game.AnimalMemory
import app.kiloquest.game.AnimalMemory.Animal
import kotlin.random.Random

private enum class MemoryPhase { LOOK, PLAY, RETRY, COMPLETE, FINISHED }

private val Animal.symbol: String
    get() = when (this) {
        Animal.FOX -> "🦊"
        Animal.RABBIT -> "🐰"
        Animal.OWL -> "🦉"
        Animal.TURTLE -> "🐢"
    }

@get:StringRes
private val Animal.nameRes: Int
    get() = when (this) {
        Animal.FOX -> R.string.kids_memory_fox
        Animal.RABBIT -> R.string.kids_memory_rabbit
        Animal.OWL -> R.string.kids_memory_owl
        Animal.TURTLE -> R.string.kids_memory_turtle
    }

@Composable
internal fun AnimalMemorySection(style: KidsStyle) {
    var seed by rememberSaveable { mutableLongStateOf(Random.nextLong()) }
    var round by rememberSaveable { mutableIntStateOf(0) }
    var position by rememberSaveable { mutableIntStateOf(0) }
    var phase by rememberSaveable { mutableStateOf(MemoryPhase.LOOK) }
    val sequence = remember(seed, round) { AnimalMemory.sequence(seed, round) }

    val roundLabel = stringResource(R.string.kids_memory_round, round + 1, AnimalMemory.ROUND_COUNT)
    val instruction = when (phase) {
        MemoryPhase.LOOK -> R.string.kids_memory_look
        MemoryPhase.PLAY -> R.string.kids_memory_play
        MemoryPhase.RETRY -> R.string.kids_memory_retry
        MemoryPhase.COMPLETE -> R.string.kids_memory_complete
        MemoryPhase.FINISHED -> R.string.kids_memory_finished
    }
    if (phase != MemoryPhase.LOOK) {
        Text(roundLabel, style = kidsText(20), color = style.text)
        Text(stringResource(instruction), modifier = Modifier.politeLive(), style = kidsText(22), color = style.text)
    }

    when (phase) {
        MemoryPhase.LOOK -> {
            AnimalMemoryLookCard(roundLabel, sequence, style)
            BigActionButton(stringResource(R.string.kids_memory_ready), {
                position = 0
                phase = MemoryPhase.PLAY
            }, style, Modifier.fillMaxWidth())
        }
        MemoryPhase.PLAY -> {
            Text(stringResource(R.string.kids_memory_progress, position, sequence.size),
                modifier = Modifier.politeLive(), style = kidsText(18), color = style.text)
            Animal.entries.chunked(2).forEach { choices ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    choices.forEach { animal ->
                        BigActionButton(
                            stringResource(R.string.kids_memory_choice, animal.symbol, stringResource(animal.nameRes)),
                            {
                                if (phase == MemoryPhase.PLAY) {
                                    when (AnimalMemory.guess(sequence, position, animal)) {
                                        AnimalMemory.Guess.KEEP_GOING -> position++
                                        AnimalMemory.Guess.RETRY -> phase = MemoryPhase.RETRY
                                        AnimalMemory.Guess.ROUND_COMPLETE -> phase =
                                            if (round == AnimalMemory.ROUND_COUNT - 1) MemoryPhase.FINISHED else MemoryPhase.COMPLETE
                                    }
                                }
                            },
                            style, Modifier.weight(1f), kind = ButtonKind.SECONDARY, labelSp = 16,
                        )
                    }
                }
            }
        }
        MemoryPhase.RETRY -> BigActionButton(stringResource(R.string.kids_memory_see_again), {
            position = 0
            phase = MemoryPhase.LOOK
        }, style, Modifier.fillMaxWidth())
        MemoryPhase.COMPLETE -> BigActionButton(stringResource(R.string.kids_memory_next), {
            round++
            position = 0
            phase = MemoryPhase.LOOK
        }, style, Modifier.fillMaxWidth())
        MemoryPhase.FINISHED -> BigActionButton(stringResource(R.string.kids_memory_restart), {
            seed = Random.nextLong()
            round = 0
            position = 0
            phase = MemoryPhase.LOOK
        }, style, Modifier.fillMaxWidth())
    }
}

/** A static, top-to-bottom cue card; the ordered names are the only spoken rows. */
@Composable
internal fun AnimalMemoryLookCard(roundLabel: String, sequence: List<Animal>, style: KidsStyle) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = style.container) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(shape = RoundedCornerShape(12.dp), color = style.accent, contentColor = style.onAccent) {
                Text(roundLabel, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = kidsText(16))
            }
            Surface(shape = RoundedCornerShape(16.dp), color = style.bg, contentColor = style.text) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.kids_memory_look),
                        modifier = Modifier.asHeading().politeLive(),
                        style = kidsText(22),
                    )
                    sequence.forEachIndexed { index, animal ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(animal.symbol, modifier = Modifier.clearAndSetSemantics {}, style = kidsText(24))
                            Text(
                                stringResource(R.string.kids_memory_sequence_item, index + 1, stringResource(animal.nameRes)),
                                modifier = Modifier.weight(1f),
                                style = kidsText(20),
                            )
                        }
                    }
                }
            }
        }
    }
}
