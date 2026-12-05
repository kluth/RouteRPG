package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kiloquest.ui.KiloQuestTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class DiaryEmptyResultsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun noSearchMatchesShowsHeadingAndOneResetAtLargeType() {
        verifyState(true, R.string.diary_search_empty_title, R.string.diary_search_empty)
    }

    @Test fun emptyCategoryUsesItsOwnHeadingAndOneResetAtLargeType() {
        verifyState(false, R.string.diary_filter_empty_title, R.string.diary_filter_empty)
    }

    private fun verifyState(searching: Boolean, title: Int, body: Int) {
        var resets = 0
        val titleText = rule.activity.getString(title)
        val bodyText = rule.activity.getString(body)
        val resetText = rule.activity.getString(R.string.diary_filter_reset)
        rule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 1.8f)) {
                KiloQuestTheme {
                    Surface(Modifier.width(256.dp)) {
                        DiaryEmptyResults(searching) { resets++ }
                    }
                }
            }
        }

        rule.onAllNodes(hasClickAction(), useUnmergedTree = true).assertCountEquals(1)
        rule.onNodeWithText(titleText)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
            .assertIsDisplayed()
        rule.onNodeWithText(bodyText).assertIsDisplayed()
        rule.onNodeWithText(resetText).assertIsDisplayed().performClick()
        rule.runOnIdle { assertEquals(1, resets) }
    }
}
