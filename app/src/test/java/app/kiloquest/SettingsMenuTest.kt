package app.kiloquest

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.work.Configuration
import androidx.work.WorkManager
import app.kiloquest.ui.KiloQuestTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h720dp-port-notnight-xxhdpi")
class SettingsMenuTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
    private fun page(id: String) = rule.onNodeWithTag("settings-page-$id")
    private fun open(id: String) = rule.onNodeWithTag("settings-menu-$id").performScrollTo().performClick()
    private fun systemBack() = rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }

    @Test
    fun sixMenusAndHelpAreReachableAtDoubleTextSize() {
        val nav = NavController(rule.activity.application)
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                KiloQuestTheme(dark = false) { SettingsScreen(UiState(), nav) }
            }
        }
        page("OVERVIEW").assertIsDisplayed()
        for ((key, setting) in listOf(
            "ROUTE" to R.string.set_avoid_tolls,
            "VOICE" to R.string.set_navi_voice,
            "FAMILY" to R.string.kids_age,
            "DEVICES" to R.string.set_pair,
            "APPEARANCE" to R.string.set_theme,
            "DATA" to R.string.set_storage,
            "HELP" to R.string.set_selftest,
        )) {
            open(key)
            page(key).assertIsDisplayed()
            text(setting).performScrollTo().assertIsDisplayed()
            if (key != "ROUTE") text(R.string.set_avoid_tolls).assertDoesNotExist()
            systemBack()
            page("OVERVIEW").assertIsDisplayed()
        }
    }

    @Test
    fun appearanceHeadingsAndThemeChoicesHaveDistinctNavigationAtDoubleTextSize() {
        val nav = NavController(rule.activity.application)
        val before = nav.state.value.settings
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                KiloQuestTheme(dark = false) { SettingsScreen(UiState(), nav) }
            }
        }
        open("APPEARANCE")
        for (id in listOf(R.string.sec_display, R.string.settings_power_group)) {
            rule.onNode(
                hasText(rule.activity.getString(id)) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
            ).performScrollTo().assertIsDisplayed()
        }
        text(R.string.set_theme).performScrollTo().performClick()
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup), useUnmergedTree = true)
            .assertCountEquals(1)
        val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        rule.onAllNodes(radio).assertCountEquals(3)
        for (id in listOf(R.string.theme_system, R.string.theme_light, R.string.theme_dark)) {
            rule.onNode(radio and hasText(rule.activity.getString(id))).performScrollTo().assertHeightIsAtLeast(48.dp)
        }
        rule.onNode(radio and hasText(rule.activity.getString(R.string.theme_system))).assertIsSelected()
        assertEquals(before, nav.state.value.settings)
    }

    @Test
    fun submenuRestoresAndBackLeavesOnlyAfterOverviewWithoutLosingChanges() {
        val nav = NavController(rule.activity.application)
        val prefs = rule.activity.application.getSharedPreferences("kq", Context.MODE_PRIVATE)
        val before = SettingsStore.load(prefs)
        WorkManager.initialize(rule.activity.application, Configuration.Builder().build())
        rule.runOnIdle { nav.showSettings(true) }
        val restore = StateRestorationTester(rule)
        restore.setContent {
            val state by nav.state.collectAsState()
            if (state.settingsScreen) KiloQuestTheme(dark = false) { SettingsScreen(state, nav) }
        }
        open("ROUTE")
        text(R.string.set_avoid_tolls).performScrollTo().performClick()
        restore.emulateSavedInstanceStateRestore()
        page("ROUTE").assertIsDisplayed()
        val back = rule.onNodeWithContentDescription(rule.activity.getString(R.string.settings_back_to_overview))
        back.performScrollTo().performClick()
        page("OVERVIEW").assertIsDisplayed()
        systemBack()
        page("OVERVIEW").assertDoesNotExist()
        rule.runOnIdle {
            assertFalse(nav.state.value.settingsScreen)
            assertEquals(before.copy(avoidTolls = !before.avoidTolls), SettingsStore.load(prefs))
        }
    }

    @Test
    fun privacyStatementOpensOnlyAfterExplicitBrowserAction() {
        val nav = NavController(rule.activity.application)
        val opened = mutableListOf<String>()
        val fakeHandler = object : UriHandler {
            override fun openUri(uri: String) { opened += uri }
        }
        rule.setContent {
            CompositionLocalProvider(LocalUriHandler provides fakeHandler) {
                KiloQuestTheme(dark = false) { SettingsScreen(UiState(), nav) }
            }
        }
        open("DATA")
        text(R.string.set_privacy).performScrollTo().performClick()
        text(R.string.privacy_open_browser).assertIsDisplayed()
        rule.runOnIdle { assertTrue(opened.isEmpty()) }
        text(R.string.privacy_open_browser).performClick()
        rule.runOnIdle { assertEquals(listOf("https://kluth.github.io/RouteRPG/datenschutz/"), opened) }
    }

    @Test
    fun voiceSettingsKeepNavigationCloudVoiceSeparateFromRecognition() {
        val nav = NavController(rule.activity.application)
        rule.setContent {
            val state by nav.state.collectAsState()
            KiloQuestTheme(dark = false) { SettingsScreen(state.copy(navigating = true), nav) }
        }
        open("VOICE")
        text(R.string.voice_output_local_only).performScrollTo().assertIsDisplayed()
        text(R.string.set_cloud_voice).assertDoesNotExist()
        text(R.string.set_voice_server).assertDoesNotExist()
        rule.onNodeWithText("Speech recognition without offline pack").assertDoesNotExist()
        rule.onNodeWithText("Spracherkennung ohne Offline-Paket").assertDoesNotExist()
        page("VOICE").assertIsDisplayed()
        rule.runOnIdle {
            assertFalse(nav.state.value.settings.cloudVoice)
        }
    }
}
