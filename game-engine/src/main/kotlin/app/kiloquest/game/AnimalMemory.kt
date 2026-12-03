package app.kiloquest.game

import kotlin.random.Random

/** Local, language-independent sequence memory game. No clocks or external input. */
object AnimalMemory {
    enum class Animal { FOX, RABBIT, OWL, TURTLE }
    enum class Guess { KEEP_GOING, RETRY, ROUND_COMPLETE }

    const val ROUND_COUNT = 4

    fun sequence(seed: Long, round: Int): List<Animal> {
        require(round in 0 until ROUND_COUNT)
        val random = Random(seed xor (round.toLong() shl 32))
        return List(round + 2) { Animal.entries.random(random) }
    }

    /** [position] is the number of already correct selections in the current round. */
    fun guess(sequence: List<Animal>, position: Int, animal: Animal): Guess {
        require(position in sequence.indices)
        return when {
            sequence[position] != animal -> Guess.RETRY
            position == sequence.lastIndex -> Guess.ROUND_COMPLETE
            else -> Guess.KEEP_GOING
        }
    }
}
