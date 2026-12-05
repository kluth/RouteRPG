package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h720dp-port")
class DiaryFilterPanelTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun headingsAndWrappedControlsRemainReachableAtLargeType() {
        var cleared = 0
        var openedDate: DiaryDateRange? = null
        rule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 1.8f)) {
                KiloQuestTheme {
                    var query by remember { mutableStateOf("Köln") }
                    Column(Modifier.width(256.dp).height(420.dp).verticalScroll(rememberScrollState())) {
                        DiaryFilterPanel(
                            query = query,
                            filter = DiaryFilter.ALL,
                            dateRange = DiaryDateRange.ALL,
                            favoritesOnly = false,
                            newestFirst = true,
                            showDayOrder = true,
                            onQueryChange = {
                                query = it
                                if (it.isEmpty()) cleared++
                            },
                            onFilterChange = {},
                            onDateRangeChange = { openedDate = it },
                            onFavoritesOnlyChange = {},
                            onNewestFirstChange = {},
                        )
                    }
                }
            }
        }

        val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        rule.onNodeWithText(rule.activity.getString(R.string.diary_filter_title)).assert(heading).assertIsDisplayed()
        rule.onNode(hasSetTextAction()).assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.diary_search_clear)).assertIsDisplayed().performClick()
        rule.onNodeWithText(rule.activity.getString(R.string.diary_search_clear)).assertDoesNotExist()
        rule.onNodeWithText(rule.activity.getString(R.string.diary_date_title)).assert(heading).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(DiaryDateRange.LAST_30.label))
            .performScrollTo().assertIsDisplayed().performClick()
        rule.onNodeWithText(rule.activity.getString(R.string.diary_sort_title)).assert(heading).performScrollTo().assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(1, cleared)
            assertEquals(DiaryDateRange.LAST_30, openedDate)
        }
    }
}
