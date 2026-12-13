package app.kiloquest

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
class RouteServerDialogAccessibilityTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() = AppNetwork.configure { false }

    @Test
    @Config(qualifiers = "de-rDE-w320dp-h360dp-port-notnight-mdpi")
    fun germanCompactPortraitKeepsDisclosureAndBothFieldsReachableAtDoubleText() = verifyEditor()

    @Test
    @Config(qualifiers = "en-w320dp-h360dp-port-notnight-mdpi")
    fun englishCompactPortraitKeepsDisclosureAndBothFieldsReachableAtDoubleText() = verifyEditor()

    private fun verifyEditor() {
        val app = rule.activity.application
        val nav = NavController(app)
        val prefs = app.getSharedPreferences("kq", Context.MODE_PRIVATE)
        val before = prefs.all.toMap()
        AppNetwork.configure { error("Opening and cancelling advanced server settings must not access the network") }
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                KiloQuestTheme(dark = false) { SettingsScreen(UiState(), nav) }
            }
        }
        rule.onNodeWithTag("settings-menu-ROUTE").performScrollTo().performClick()
        rule.onNodeWithTag("settings-page-ROUTE").assertIsDisplayed()
        text(R.string.set_server).performScrollTo().assertIsDisplayed().performClick()
        rule.mainClock.advanceTimeBy(600)

        text(R.string.set_server_info).assertIsDisplayed()
        val fields = listOf(R.string.set_server_url, R.string.set_server_token)
            .map { rule.onNode(hasSetTextAction() and hasText(rule.activity.getString(it))) }
        // Try the lower field first, where the disclosure pushes it below the visible dialog.
        for (field in fields.asReversed()) {
            val node = field.fetchSemanticsNode()
            if (!field.isDisplayed() || node.boundsInRoot.height + 1f < node.size.height) {
                val visible = node.boundsInRoot.height
                val measured = node.size.height
                try {
                    field.performScrollTo()
                } catch (e: AssertionError) {
                    throw AssertionError("Server field is clipped (visible ${visible}px of ${measured}px) without a scroll action", e)
                }
            }
            field.assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            val shown = field.fetchSemanticsNode()
            assertTrue("Server field must be entirely reachable after scrolling", shown.boundsInRoot.height + 1f >= shown.size.height)
        }
        text(R.string.dlg_save).assertIsDisplayed()
        text(R.string.dlg_cancel).assertIsDisplayed().performClick()
        text(R.string.set_server_info).assertDoesNotExist()
        rule.onNodeWithTag("settings-page-ROUTE").assertIsDisplayed()
        assertEquals(before, prefs.all.toMap())
        assertFalse(nav.state.value.navigating)
    }

    private fun text(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
}
