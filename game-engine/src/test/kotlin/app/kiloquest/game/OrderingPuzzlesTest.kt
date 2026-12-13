package app.kiloquest.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import app.kiloquest.game.OrderingAnimal.*

class OrderingPuzzlesTest {
    @Test fun bundledPuzzlesAgreeWithTheOneAuthoredAnswer() {
        val expected = listOf(listOf(FOX, HEDGEHOG, HARE), listOf(BEAR, MOUSE, OWL), listOf(OWL, HARE, FROG))
        assertEquals(3, OrderingPuzzles.all.size)
        assertEquals(expected.map { listOf(it) }, OrderingPuzzles.all.map { it.solutions() })
        // A passenger must hear every possible animal without needing a list on screen.
        OrderingPuzzles.all.forEach { puzzle ->
            val mentioned = puzzle.clues.flatMap {
                when (it) {
                    is OrderingClue.Before -> listOf(it.earlier, it.later)
                    is OrderingClue.Edge -> listOf(it.animal)
                }
            }
            assertEquals(puzzle.animals.toSet(), mentioned.toSet())
        }
    }

    @Test fun impossibilityAndAmbiguityAreDetectedByEnumeratingEveryPermutation() {
        val seed = OrderingPuzzles.all.first()
        assertTrue(seed.copy(clues = seed.clues + OrderingClue.Before(HEDGEHOG, FOX)).solutions().isEmpty())
        assertEquals(3, seed.copy(clues = listOf(OrderingClue.Before(FOX, HEDGEHOG))).solutions().size)
        assertEquals(6, seed.copy(clues = emptyList()).solutions().size)
        assertTrue(seed.copy(clues = listOf(OrderingClue.Before(FROG, HEDGEHOG))).solutions().isEmpty())
        assertTrue(seed.copy(animals = listOf(FOX, FOX, HARE)).solutions().isEmpty())
    }
}
