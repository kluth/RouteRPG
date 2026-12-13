package app.kiloquest.game

enum class OrderingAnimal { FOX, HEDGEHOG, HARE, BEAR, MOUSE, OWL, FROG }

sealed interface OrderingClue {
    data class Before(val earlier: OrderingAnimal, val later: OrderingAnimal) : OrderingClue
    data class Edge(val animal: OrderingAnimal, val first: Boolean) : OrderingClue
}

enum class OrderingHint { START_FROM_BACK, START_FROM_FRONT, LINK_THE_CLUES }

data class OrderingPuzzle(
    val animals: List<OrderingAnimal>,
    val clues: List<OrderingClue>,
    val hint: OrderingHint,
) {
    /** At most 3! possibilities. The same clues are rendered and verified; no free-text solver. */
    fun solutions(): List<List<OrderingAnimal>> {
        if (animals.size != 3 || animals.toSet().size != 3) return emptyList()
        if (clues.any {
            when (it) {
                is OrderingClue.Before -> it.earlier !in animals || it.later !in animals
                is OrderingClue.Edge -> it.animal !in animals
            }
        }) return emptyList()
        return animals.flatMap { first ->
            animals.filter { it != first }.map { middle ->
                listOf(first, middle, animals.single { it != first && it != middle })
            }
        }.filter { order ->
            clues.all {
                when (it) {
                    is OrderingClue.Before -> order.indexOf(it.earlier) < order.indexOf(it.later)
                    is OrderingClue.Edge -> if (it.first) order.first() == it.animal else order.last() == it.animal
                }
            }
        }
    }
}

object OrderingPuzzles {
    val all = listOf(
        OrderingPuzzle(
            listOf(OrderingAnimal.FOX, OrderingAnimal.HEDGEHOG, OrderingAnimal.HARE),
            listOf(OrderingClue.Before(OrderingAnimal.FOX, OrderingAnimal.HEDGEHOG),
                OrderingClue.Edge(OrderingAnimal.HARE, first = false)),
            OrderingHint.START_FROM_BACK,
        ),
        OrderingPuzzle(
            listOf(OrderingAnimal.BEAR, OrderingAnimal.MOUSE, OrderingAnimal.OWL),
            listOf(OrderingClue.Edge(OrderingAnimal.BEAR, first = true),
                OrderingClue.Before(OrderingAnimal.MOUSE, OrderingAnimal.OWL)),
            OrderingHint.START_FROM_FRONT,
        ),
        OrderingPuzzle(
            listOf(OrderingAnimal.OWL, OrderingAnimal.FROG, OrderingAnimal.HARE),
            listOf(OrderingClue.Before(OrderingAnimal.OWL, OrderingAnimal.HARE),
                OrderingClue.Before(OrderingAnimal.HARE, OrderingAnimal.FROG)),
            OrderingHint.LINK_THE_CLUES,
        ),
    )
}
