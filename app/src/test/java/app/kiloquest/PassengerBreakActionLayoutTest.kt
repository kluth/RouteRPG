package app.kiloquest

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.RestStop
import app.kiloquest.nav.StopKind
import app.kiloquest.ui.KiloQuestTheme
import org.junit.After
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34], application = KiloQuestApp::class,
    shadows = [PassengerPreTripFeatureTest.QuietReminders::class],
    qualifiers = "de-rDE-w320dp-h480dp-port-notnight-mdpi",
)
class PassengerBreakActionLayoutTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() = AppNetwork.configure { false }

    @Test fun germanPortraitUsesFullWidthAtDoubleTextSize() = verify()
    @Test @Config(qualifiers = "en-rUS-w480dp-h300dp-land-notnight-mdpi")
    fun englishLandscapeUsesFullWidthAtDoubleTextSize() = verify()

    private fun verify() {
        val app = rule.activity.application as KiloQuestApp
        val nav = app.nav
        rule.runOnUiThread {
            app.audience.choose(DeviceAudience.ADULT)
            nav.showParent(true)
        }
        val before = nav.state.value
        val suggestion = BreakProposal(
            RestStop(StopKind.REST_AREA, "QA synthetic stop", LatLon(1.0, 1.0), 1800.0, 50.0, false, false),
            1200.0,
        )
        AppNetwork.configure { false }
        rule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 2f)) {
                KiloQuestTheme { ParentScreen(before.copy(breakProposal = suggestion), nav) }
            }
        }
        for (id in listOf(R.string.break_accept, R.string.break_later)) {
            val label = rule.activity.getString(id)
            rule.onNode(hasText(label) and hasClickAction()).performScrollTo()
                .assertIsDisplayed().assertHeightIsAtLeast(52.dp).assertWidthIsAtLeast(224.dp)
        }
        assertSame(before, nav.state.value)
    }
}
