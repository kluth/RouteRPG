package app.kiloquest

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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
class DeviceSettingsSafetyNoteTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() = AppNetwork.configure { false }

    @Test
    @Config(qualifiers = "de-rDE-w320dp-h480dp-port-notnight-mdpi")
    fun germanSafetyNoteIsReadOnlyAtDoubleText() = verifyDevices()

    @Test
    @Config(qualifiers = "en-w480dp-h300dp-land-notnight-mdpi")
    fun englishSafetyNoteIsReadOnlyAtDoubleText() = verifyDevices()

    private fun verifyDevices() {
        val app = rule.activity.application
        val nav = NavController(app)
        val prefs = app.getSharedPreferences("kq", Context.MODE_PRIVATE)
        val before = SettingsStore.load(prefs)
        AppNetwork.configure { error("Device settings proof must not use the network") }
        rule.setContent {
            val state by nav.state.collectAsState()
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                KiloQuestTheme(dark = false) { SettingsScreen(state, nav) }
            }
        }
        rule.onNodeWithTag("settings-menu-DEVICES").performScrollTo().performClick()
        rule.onNodeWithTag("settings-page-DEVICES").assertIsDisplayed()

        val switchRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
        text(R.string.set_pair).performScrollTo().assertIsDisplayed().assertHasClickAction()
        text(R.string.car_simple_map).performScrollTo().assertIsDisplayed().assert(switchRole)
        val control = text(R.string.set_car_games)
        val guidance = text(R.string.set_car_games_hint)
        control.performScrollTo().assertIsDisplayed().assert(switchRole).assertIsOff().assertHeightIsAtLeast(56.dp)
        guidance.performScrollTo().assertIsDisplayed().assertHasNoClickAction().assert(!switchRole)
        assertEquals(before, SettingsStore.load(prefs))

        guidance.performTouchInput { click(center) }
        control.performScrollTo().assertHasClickAction().assertIsOff()
        assertEquals(before, SettingsStore.load(prefs))
        assertFalse(nav.state.value.navigating)
    }

    private fun text(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
}
