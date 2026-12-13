package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.OfflinePack
import app.kiloquest.nav.PolylineCodec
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
class OfflinePackRenameKeyboardTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() = AppNetwork.configure { false }

    @Test
    @Config(qualifiers = "de-rDE-w480dp-h300dp-land-notnight-mdpi")
    fun narrowLandscapeTransfersKeyboardFocusIntoExplicitRename() = checkEntry(InputMode.Keyboard)

    @Test
    @Config(qualifiers = "en-w320dp-h480dp-port-notnight-mdpi")
    fun smallPortraitTransfersKeyboardFocusIntoExplicitRename() = checkEntry(InputMode.Keyboard)

    @Test
    @Config(qualifiers = "en-w320dp-h480dp-port-notnight-mdpi")
    fun tappingToRenameDoesNotAutomaticallyFocusTheField() = checkEntry(InputMode.Touch)

    @OptIn(ExperimentalComposeUiApi::class)
    private fun checkEntry(mode: InputMode) {
        val app = rule.activity.application
        val pack = OfflinePack(
            id = "qa-pack-rename-focus",
            name = "Synthetic roadbook",
            destinationName = "Synthetic destination",
            createdDay = 0,
            shape = PolylineCodec.encode(listOf(LatLon(-40.0, -126.0), LatLon(-39.8, -126.0))),
            lengthMeters = 22_239.0,
            durationSeconds = 1200.0,
            mapMb = 82,
        )
        val store = OfflineStore(app)
        store.save(pack)
        val nav = NavController(app)
        val before = nav.state.value
        val input = object : InputModeManager {
            override val inputMode = mode
            override fun requestInputMode(inputMode: InputMode) = inputMode == mode
        }
        InstrumentationRegistry.getInstrumentation().setInTouchMode(mode == InputMode.Touch)
        AppNetwork.configure { error("Offline rename must not use the network") }
        try {
            rule.setContent {
                val state by nav.state.collectAsState()
                CompositionLocalProvider(
                    LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f),
                    LocalInputModeManager provides input,
                ) {
                    KiloQuestTheme(dark = false) { TripScreen(state, nav) }
                }
            }
            val rename = text(R.string.pack_alias_change).performScrollTo().assertIsDisplayed()
            if (mode == InputMode.Keyboard) {
                rename.performSemanticsAction(SemanticsActions.RequestFocus) {
                    assertTrue("Keyboard has to acquire the original button before activation", it())
                }.assertIsFocused()
            }
            rename.performClick()
            val field = rule.onNode(hasSetTextAction() and hasText(rule.activity.getString(R.string.pack_alias_name)))
            if (mode == InputMode.Keyboard) {
                field.assertIsFocused().assertIsDisplayed()
            } else {
                field.assertIsNotFocused()
            }
            field.performTextReplacement("Unsaved alias")
            text(R.string.pack_alias_cancel).performScrollTo().assertIsDisplayed().performClick()
            text(R.string.pack_alias_change).performScrollTo().assertIsDisplayed()
            assertEquals(before, nav.state.value)
            assertEquals(pack, store.load(pack.id))
            assertTrue(store.names(store.list()).isEmpty())
        } finally {
            store.delete(pack.id)
        }
    }

    private fun text(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
}
