package app.kiloquest

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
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
class VoiceSettingsHeadingTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(qualifiers = "de-w320dp-h480dp-port-notnight-mdpi")
    fun germanSmallPortrait() = verifyVoiceHeadings("Was Kilo sagt", "Was Kilo hört")

    @Test
    @Config(qualifiers = "en-w480dp-h300dp-land-notnight-mdpi")
    fun englishSmallLandscape() = verifyVoiceHeadings("What Kilo says", "What Kilo hears")

    private fun verifyVoiceHeadings(output: String, input: String) {
        val nav = NavController(rule.activity.application)
        val prefs = rule.activity.application.getSharedPreferences("kq", Context.MODE_PRIVATE)
        val before = SettingsStore.load(prefs)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                KiloQuestTheme(dark = false) { SettingsScreen(UiState(voiceAvailable = false), nav) }
            }
        }
        rule.onNodeWithTag("settings-menu-VOICE").performScrollTo().performClick()
        val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        val switch = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
        rule.onAllNodes(heading).assertCountEquals(3)
        rule.onNodeWithText(rule.activity.getString(R.string.settings_page_voice)).assert(heading)
        rule.onNodeWithText(output).assert(heading).assertHasNoClickAction().performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.set_navi_voice)).assert(switch)
            .performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(input).assert(heading).assertHasNoClickAction().performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.set_voice_commands)).assert(switch)
            .performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.voice_mode)).assert(switch).assertIsNotEnabled()
        rule.runOnIdle { assertEquals(before, SettingsStore.load(prefs)) }
    }
}
