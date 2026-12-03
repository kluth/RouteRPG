package app.kiloquest.ui.kids

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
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

    Text(stringResource(R.string.kids_memory_round, round + 1, AnimalMemory.ROUND_COUNT),
        style = kidsText(20), color = style.text)
    val instruction = when (phase) {
        MemoryPhase.LOOK -> R.string.kids_memory_look
        MemoryPhase.PLAY -> R.string.kids_memory_play
        MemoryPhase.RETRY -> R.string.kids_memory_retry
        MemoryPhase.COMPLETE -> R.string.kids_memory_complete
        MemoryPhase.FINISHED -> R.string.kids_memory_finished
    }
    Text(stringResource(instruction), modifier = Modifier.politeLive(), style = kidsText(22), color = style.text)

    when (phase) {
        MemoryPhase.LOOK -> {
            sequence.forEachIndexed { index, animal ->
                Text(
                    stringResource(R.string.kids_memory_sequence_item, index + 1, animal.symbol, stringResource(animal.nameRes)),
                    style = kidsText(22), color = style.text,
                )
            }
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
