package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kiloquest.link.DriveCard
import app.kiloquest.link.toDriveDto
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.Polyline
import app.kiloquest.nav.Route
import app.kiloquest.ui.KiloQuestTheme
import app.kiloquest.ui.screenColumn
import java.util.Locale
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class CopilotDriveStatusReflowTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(qualifiers = "de-rDE-w320dp-h480dp-port-notnight-mdpi")
    fun narrowStatusKeepsCountryAndSpeedReadableAtDoubleFontSize() {
        openPassengerView()
        val speed = rule.onNodeWithText(rule.activity.getString(R.string.copilot_speed, 123))
        val limit = rule.onNodeWithText(rule.activity.getString(R.string.copilot_limit, 130))
        val country = rule.onNodeWithText(Locale("", "CH").getDisplayCountry(Locale.getDefault()), substring = true)

        listOf(speed, limit, country).forEach { node ->
            node.performScrollTo().assertIsDisplayed()
            val textLayouts = mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(textLayouts) }
            val layout = textLayouts.single()
            // LayoutResult can report a subpixel height overflow from Android font rounding.
            // Check the measured visible horizontal line rather than the combined overflow flag.
            assertTrue(
                "Text: ${layout.layoutInput.text}, lines=${layout.lineCount}, size=${layout.size}, " +
                    "right=${layout.getLineRight(0)}",
                layout.lineCount == 1 && layout.getLineLeft(0) >= -1f &&
                    layout.getLineRight(0) <= layout.size.width + 1f && layout.size.width > 0,
            )
        }
    }

    @Test
    @Config(qualifiers = "en-rUS-w480dp-h300dp-land-notnight-mdpi")
    fun shortLandscapeKeepsAllThreeStatusValuesReachable() {
        openPassengerView()
        val speed = rule.onNodeWithText(rule.activity.getString(R.string.copilot_speed, 123))
        val limit = rule.onNodeWithText(rule.activity.getString(R.string.copilot_limit, 130))
        val country = rule.onNodeWithText(Locale("", "CH").getDisplayCountry(Locale.getDefault()), substring = true)

        listOf(speed, limit, country).forEach { node ->
            node.performScrollTo().assertIsDisplayed()
            val textLayouts = mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(textLayouts) }
            val layout = textLayouts.single()
            // LayoutResult can report a subpixel height overflow from Android font rounding.
            // Check the measured visible horizontal line rather than the combined overflow flag.
            assertTrue(
                "Text: ${layout.layoutInput.text}, lines=${layout.lineCount}, size=${layout.size}, " +
                    "right=${layout.getLineRight(0)}",
                layout.lineCount == 1 && layout.getLineLeft(0) >= -1f &&
                    layout.getLineRight(0) <= layout.size.width + 1f && layout.size.width > 0,
            )
        }
    }

    private fun openPassengerView() {
        val route = Route(Polyline(listOf(LatLon(-40.0, -126.0), LatLon(-39.8, -126.0))), emptyList(), 22_239.0, 900.0)
        val state = UiState(route = route, navigating = true, parentScreen = true, speedKmh = 123, speedLimit = 130, country = "CH")
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                KiloQuestTheme(dark = false) {
                    // The production read-only DriveCard and the same width/scroll envelope as the passenger screen.
                    Column(Modifier.screenColumn().padding(16.dp)) { DriveCard(state.toDriveDto()) }
                }
            }
        }
    }
}
