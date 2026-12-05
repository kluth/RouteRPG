package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kiloquest.game.AgeBand
import app.kiloquest.game.AnimalMemory.Animal
import app.kiloquest.ui.KiloQuestTheme
import app.kiloquest.ui.kids.AnimalMemoryLookCard
import app.kiloquest.ui.kids.KidsPalette
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h720dp-port")
class AnimalMemoryLookCardTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun instructionsAndNumberedAnimalsStayReadableAtLargeType() {
        val round = rule.activity.getString(R.string.kids_memory_round, 1, 4)
        rule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 1.8f)) {
                KiloQuestTheme {
                    Column(Modifier.width(256.dp)) {
                        AnimalMemoryLookCard(
                            round,
                            listOf(Animal.FOX, Animal.TURTLE),
                            KidsPalette.style(AgeBand.MINI, dark = false),
                        )
                    }
                }
            }
        }
        rule.onNodeWithText(round).assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.kids_memory_look))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
            .assertIsDisplayed()
        listOf(R.string.kids_memory_fox, R.string.kids_memory_turtle).forEachIndexed { index, name ->
            rule.onNodeWithText(rule.activity.getString(
                R.string.kids_memory_sequence_item, index + 1, rule.activity.getString(name),
            )).assertIsDisplayed()
        }
        rule.onNodeWithText("🦊").assertDoesNotExist()
    }

    @Test fun introTextPairsPassContrastForEveryPalette() {
        AgeBand.entries.forEach { band ->
            listOf(false, true).forEach { dark ->
                val style = KidsPalette.style(band, dark)
                assertTrue(KidsPalette.contrast(style.bg, style.text) >= 4.5)
                assertTrue(KidsPalette.contrast(style.accent, style.onAccent) >= 4.5)
            }
        }
    }
}
