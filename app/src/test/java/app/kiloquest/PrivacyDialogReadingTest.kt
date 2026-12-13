package app.kiloquest

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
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
@Config(sdk = [34], application = Application::class)
class PrivacyDialogReadingTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(qualifiers = "de-rDE-w320dp-h480dp-port-notnight-mdpi")
    fun germanNarrowPortrait() = checkParagraphs()

    @Test
    @Config(qualifiers = "en-w480dp-h300dp-land-notnight-mdpi")
    fun englishSmallLandscape() = checkParagraphs()

    private fun checkParagraphs() {
        val app = rule.activity.application
        val nav = NavController(app)
        val prefs = app.getSharedPreferences("kq", Context.MODE_PRIVATE)
        val before = SettingsStore.load(prefs)
        val opened = arrayListOf<String>()
        val fakeHandler = object : UriHandler {
            override fun openUri(uri: String) { opened += uri }
        }
        rule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f),
                LocalUriHandler provides fakeHandler,
            ) {
                KiloQuestTheme(dark = false) { SettingsScreen(UiState(), nav) }
            }
        }
        rule.onNodeWithTag("settings-menu-DATA").performScrollTo().performClick()
        fun text(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
        text(R.string.set_privacy).performScrollTo().performClick()
        val policy = rule.activity.getString(R.string.privacy_text)
        val paragraphs = policy.split("\n\n")
        assertTrue(paragraphs.size > 2)
        rule.onNodeWithText(policy).assertDoesNotExist()
        for (paragraph in paragraphs) {
            rule.onNodeWithText(paragraph).assertHasNoClickAction().performScrollTo().assertIsDisplayed()
        }
        text(R.string.privacy_open_browser).assertHasClickAction().assertIsDisplayed()
        rule.runOnIdle { assertTrue(opened.isEmpty()) }
        text(R.string.dlg_close).assertIsDisplayed().performClick()
        text(R.string.privacy_open_browser).assertDoesNotExist()
        rule.onNodeWithTag("settings-page-DATA").assertIsDisplayed()
        rule.runOnIdle {
            assertTrue(opened.isEmpty())
            assertEquals(before, SettingsStore.load(prefs))
        }
    }
}
