package app.kiloquest.game

import app.kiloquest.game.AnimalMemory.Animal.*
import app.kiloquest.game.AnimalMemory.Guess.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class AnimalMemoryTest {
    @Test
    fun roundsLengthenAndRestoringTheSeedRestoresTheChallenge() {
        for (round in 0 until AnimalMemory.ROUND_COUNT) {
            val sequence = AnimalMemory.sequence(47, round)
            assertEquals(round + 2, sequence.size)
            assertEquals(sequence, AnimalMemory.sequence(47, round))
        }
        assertTrue((1L..16L).map { AnimalMemory.sequence(it, 0) }.distinct().size > 1)
    }

    @Test
    fun repeatedAnimalsStillRequireEachSelectionAndOnlyLastGuessCompletes() {
        val sequence = listOf(FOX, FOX, OWL)
        assertEquals(KEEP_GOING, AnimalMemory.guess(sequence, 0, FOX))
        assertEquals(KEEP_GOING, AnimalMemory.guess(sequence, 1, FOX))
        assertEquals(ROUND_COMPLETE, AnimalMemory.guess(sequence, 2, OWL))
    }

    @Test
    fun wrongSelectionCanRetryTheSameRoundWithoutAdvancing() {
        val sequence = listOf(TURTLE, RABBIT)
        assertEquals(KEEP_GOING, AnimalMemory.guess(sequence, 0, TURTLE))
        assertEquals(RETRY, AnimalMemory.guess(sequence, 1, FOX))
        assertEquals(KEEP_GOING, AnimalMemory.guess(sequence, 0, TURTLE))
        assertEquals(ROUND_COMPLETE, AnimalMemory.guess(sequence, 1, RABBIT))
    }

    @Test
    fun nextRoundAndNextGuessAreBounded() {
        assertFailsWith<IllegalArgumentException> { AnimalMemory.sequence(0, AnimalMemory.ROUND_COUNT) }
        assertFailsWith<IllegalArgumentException> { AnimalMemory.guess(listOf(OWL), 1, OWL) }
    }
}
