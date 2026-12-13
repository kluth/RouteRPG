package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.Polyline
import app.kiloquest.nav.Route
import app.kiloquest.ui.KiloQuestTheme
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class RoutePreviewActionsAccessibilityTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() = AppNetwork.configure { false }

    @Test
    @Config(qualifiers = "de-rDE-w320dp-h480dp-port-notnight-mdpi")
    fun germanCompactPreviewDoesNotCutEitherActionAtDoubleText() = verifyFooter(2f)

    @Test
    @Config(qualifiers = "en-w320dp-h300dp-land-notnight-mdpi")
    fun englishShortPreviewDoesNotCutEitherActionAtDoubleText() = verifyFooter(2f)

    @Test
    @Config(qualifiers = "en-w480dp-h360dp-land-notnight-mdpi")
    fun normalTextKeepsBothActionsVisibleOnOneRow() = verifyFooter(1f, assertSameRow = true)

    private fun verifyFooter(fontScale: Float, assertSameRow: Boolean = false) {
        val nav = NavController(rule.activity.application)
        val route = Route(Polyline(listOf(LatLon(-40.0, -126.0), LatLon(-39.8, -126.0))), emptyList(), 22_239.0, 900.0)
        val preview = UiState(route = route, navigating = false)
        val before = nav.state.value
        AppNetwork.configure { false }
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = fontScale)) {
                KiloQuestTheme(dark = false) { Box(Modifier.fillMaxSize()) { AppOverlays(preview, nav) } }
            }
        }
        val start = rule.onNodeWithText(rule.activity.getString(R.string.start_navigation))
        val quests = rule.onNodeWithText(rule.activity.getString(R.string.kids_open))
        start.assertIsDisplayed().assertHasClickAction().assertHeightIsAtLeast(56.dp)
        quests.assertIsDisplayed().assertHasClickAction().assertHeightIsAtLeast(56.dp)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick))
        for (res in listOf(R.string.start_navigation, R.string.kids_open)) {
            val label = rule.activity.getString(res)
            val actual = mutableListOf<TextLayoutResult>()
            rule.onNodeWithText(label, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(actual)) }
            val layout = actual.single()
            // Android's fractional line units can differ from rounded layout pixels by less than 1px.
            assertTrue(
                "$label clipped: lines=${layout.lineCount}, shown=${layout.getLineEnd(0, visibleEnd = true)} of ${label.length}, " +
                    "right=${layout.getLineRight(0)}, bottom=${layout.getLineBottom(0)}, size=${layout.size}",
                layout.lineCount == 1 && layout.getLineEnd(0, visibleEnd = true) == label.length &&
                    layout.getLineLeft(0) >= -1f && layout.getLineRight(0) <= layout.size.width + 1f &&
                    layout.getLineBottom(0) <= layout.size.height + 1f,
            )
        }
        if (assertSameRow) {
            assertEquals(start.fetchSemanticsNode().boundsInRoot.center.y, quests.fetchSemanticsNode().boundsInRoot.center.y, 1f)
        }
        val packageAction = rule.onNodeWithText(rule.activity.getString(R.string.pkg_button, preview.pkg.estimatedMb))
        packageAction.performScrollTo().assertIsDisplayed().assertHasClickAction()
        // Scrolling only the details must leave the primary actions reachable.
        start.assertIsDisplayed().assertHeightIsAtLeast(56.dp)
        quests.assertIsDisplayed().assertHeightIsAtLeast(56.dp)
        assertEquals(before, nav.state.value)
        assertFalse(nav.state.value.navigating)
    }
}
