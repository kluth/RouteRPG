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
import app.kiloquest.ui.KiloQuestTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h720dp-port")
class RoadbookStageHeadingTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun stageStatusesAreReadableTextAndDestinationsStayHeadingsAtLargeType() {
        val stages = RoadbookStageStatus.entries
        val destinations = listOf("Bonn", "Köln", "Duisburg")
        rule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 1.8f)) {
                KiloQuestTheme {
                    Column(Modifier.width(256.dp)) {
                        stages.forEachIndexed { index, status ->
                            RoadbookStageHeading(index + 1, destinations[index], status)
                        }
                    }
                }
            }
        }

        stages.forEachIndexed { index, status ->
            rule.onNodeWithText(rule.activity.getString(status.label)).assertIsDisplayed()
            val title = rule.activity.getString(R.string.trip_stage, index + 1, destinations[index])
            rule.onNodeWithText(title)
                .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
                .assertIsDisplayed()
        }
    }
}
