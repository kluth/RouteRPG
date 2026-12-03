package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import app.kiloquest.ui.KiloQuestTheme
import org.junit.Assert.assertEquals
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
class RoadbookStageSearchTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun largeFontStacksLabeledSearchAndKeepsItUsable() {
        var submitted: String? = null
        val label = rule.activity.getString(R.string.roadbook_search_label)
        val button = rule.activity.getString(R.string.search_action)
        rule.setContent {
            var query by remember { mutableStateOf("") }
            val scale = Density(LocalDensity.current.density, fontScale = 1.8f)
            CompositionLocalProvider(LocalDensity provides scale) {
                KiloQuestTheme {
                    RoadbookStageSearch(query, { query = it }, { submitted = query }, enabled = true)
                }
            }
        }

        rule.onNodeWithText(label).assertExists()
        val field = rule.onNode(hasSetTextAction())
        val search = rule.onNodeWithText(button)
        assertTrue(search.fetchSemanticsNode().boundsInRoot.top >= field.fetchSemanticsNode().boundsInRoot.bottom)
        field.performTextInput("Berlin")
        search.performClick()
        rule.runOnIdle { assertEquals("Berlin", submitted) }
    }
}
