package app.kiloquest.game

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.w3c.dom.Element

class LookoutCatalogTest {
    @Test fun allSceneAgePairsOfferTwoDistinctOptionsAndAGeneralAlternative() {
        for (age in AgeBand.entries) for (scene in LookoutScene.entries) {
            val result = LookoutCatalog.options(age, scene)
            assertEquals(2, result.size)
            assertEquals(2, result.toSet().size)
            assertEquals(LookoutPrompt.DRAW, result.last())
            assertEquals(result, LookoutCatalog.options(age, scene))
        }
    }

    @Test fun missingContextNeverSuggestsLocationSpecificContent() {
        for (age in AgeBand.entries) {
            assertEquals(listOf(LookoutPrompt.RED_THINGS, LookoutPrompt.DRAW), LookoutCatalog.options(age))
        }
    }

    @Test fun knownNonMountainSceneUsesItsObservation() {
        val expected = mapOf(
            LookoutScene.CITY to LookoutPrompt.SHUTTERS,
            LookoutScene.COUNTRYSIDE to LookoutPrompt.FIELD_ANIMAL,
            LookoutScene.WOODS to LookoutPrompt.ODD_TREE,
            LookoutScene.WATER to LookoutPrompt.REFLECTION,
        )
        for (age in AgeBand.entries) for ((scene, prompt) in expected) {
            assertEquals(prompt, LookoutCatalog.options(age, scene).first())
        }
    }

    @Test fun theGipfeldetektivUsesTheMatchingAgeQuestion() {
        val expected = listOf(LookoutPrompt.TURTLE_MOUNTAIN, LookoutPrompt.SHARP_AND_ROUND, LookoutPrompt.HEIGHT_OR_DISTANCE)
        assertEquals(expected, AgeBand.entries.map { LookoutCatalog.options(it, LookoutScene.MOUNTAINS).first() })
    }

    @Test fun localizationContainsExactlyAllKeysAndNoArguments() {
        val files = listOf("values", "values-de").map { directory ->
            File("../app/src/main/res/$directory/lookout.xml")
        }
        val expected = LookoutPrompt.entries.map { it.textKey }.toSet()
        assertEquals(9, expected.size)
        val texts = files.map { file ->
            val strings = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName("string")
            val keys = (0 until strings.length).map { (strings.item(it) as Element).let { e -> e.getAttribute("name") to e.textContent.trim() } }
            assertEquals(expected, keys.map { it.first }.toSet())
            assertEquals(expected.size, keys.size)
            assertTrue(keys.all { (_, value) -> value.endsWith("?") && '%' !in value && value.length in 12..100 })
            keys.toMap()
        }
        assertTrue(expected.all { texts[0][it] != texts[1][it] })
    }

    @Test fun noPromptEntersScoredRouteCatalog() {
        val keys = LookoutPrompt.entries.map { it.textKey }.toSet()
        assertFalse(QuestCatalog.default.any { it.textKey in keys || it.optionKeys.any(keys::contains) })
    }
}
