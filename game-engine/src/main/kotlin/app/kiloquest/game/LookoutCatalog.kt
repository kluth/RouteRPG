package app.kiloquest.game

/** A manually chosen or separately confirmed setting. This library never infers it. */
enum class LookoutScene { CITY, COUNTRYSIDE, WOODS, WATER, MOUNTAINS, UNKNOWN }

/** A localized observation prompt, deliberately separate from scored route quests. */
enum class LookoutPrompt(val textKey: String) {
    DRAW("lookout_draw"),
    RED_THINGS("lookout_red_things"),
    SHUTTERS("lookout_shutters"),
    FIELD_ANIMAL("lookout_field_animal"),
    ODD_TREE("lookout_odd_tree"),
    REFLECTION("lookout_reflection"),
    TURTLE_MOUNTAIN("lookout_turtle_mountain"),
    SHARP_AND_ROUND("lookout_sharp_and_round"),
    HEIGHT_OR_DISTANCE("lookout_height_or_distance"),
}

/** Supplies two local options only. It never advances, speaks, scores, or persists a choice. */
object LookoutCatalog {
    fun options(age: AgeBand, scene: LookoutScene = LookoutScene.UNKNOWN): List<LookoutPrompt> {
        val first = when (scene) {
            LookoutScene.CITY -> LookoutPrompt.SHUTTERS
            LookoutScene.COUNTRYSIDE -> LookoutPrompt.FIELD_ANIMAL
            LookoutScene.WOODS -> LookoutPrompt.ODD_TREE
            LookoutScene.WATER -> LookoutPrompt.REFLECTION
            LookoutScene.MOUNTAINS -> when (age) {
                AgeBand.MINI -> LookoutPrompt.TURTLE_MOUNTAIN
                AgeBand.EXPLORER -> LookoutPrompt.SHARP_AND_ROUND
                AgeBand.PRO -> LookoutPrompt.HEIGHT_OR_DISTANCE
            }
            LookoutScene.UNKNOWN -> LookoutPrompt.RED_THINGS
        }
        return listOf(first, LookoutPrompt.DRAW)
    }
}
