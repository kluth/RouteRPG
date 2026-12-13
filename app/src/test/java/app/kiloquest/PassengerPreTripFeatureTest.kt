package app.kiloquest

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import app.kiloquest.ui.KiloQuestTheme
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "de-w320dp-h480dp", application = KiloQuestApp::class, shadows = [PassengerPreTripFeatureTest.QuietReminders::class])
class PassengerPreTripFeatureTest {
    @Implements(ReminderScheduler::class)
    class QuietReminders {
        @Implementation
        fun sync(context: Context, enabled: Boolean) = Unit
    }

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() = AppNetwork.configure { false }

    private val app get() = rule.activity.application as KiloQuestApp
    private val nav get() = app.nav
    private fun string(id: Int) = rule.activity.getString(id)
    private fun text(id: Int) = rule.onNodeWithText(string(id))
    private fun tap(id: Int) = rule.onNode(hasText(string(id)) and hasClickAction()).performScrollTo().performClick()
    private fun tapLiteral(value: String) = rule.onNode(hasText(value) and hasClickAction()).performScrollTo().performClick()
    private fun field(id: Int) = rule.onNode(hasText(string(id)) and hasSetTextAction())

    private fun changeState(block: (UiState) -> UiState) {
        rule.runOnUiThread {
            @Suppress("UNCHECKED_CAST")
            val state = NavController::class.java.getDeclaredField("_state").apply { isAccessible = true }
                .get(nav) as MutableStateFlow<UiState>
            state.value = block(state.value)
        }
    }

    private fun mount(parent: Boolean) {
        rule.runOnUiThread {
            app.audience.choose(DeviceAudience.ADULT)
            if (parent) nav.showParent(true) else nav.showSettings(true)
        }
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                KiloQuestTheme {
                    val value = nav.state.collectAsState().value
                    if (parent) ParentScreen(value, nav) else SettingsScreen(value, nav)
                }
            }
        }
    }

    @Test fun sampleHelpUsesActualSettingsAndLeavesExistingTripPolicyAlone() {
        mount(parent = false)
        val before = nav.state.value
        rule.onNodeWithTag("settings-menu-HELP").performScrollTo().performClick()
        tap(R.string.sample_trip_title)
        text(R.string.sample_trip_fictional).performScrollTo().assertIsDisplayed()
        text(R.string.sample_trip_driver_example).assertDoesNotExist()
        tap(R.string.sample_trip_driver)
        text(R.string.sample_trip_driver_example).performScrollTo().assertIsDisplayed()
        tap(R.string.sample_trip_passenger)
        text(R.string.sample_trip_passenger_example).performScrollTo().assertIsDisplayed()
        text(R.string.sample_trip_driver_example).assertDoesNotExist()
        tap(R.string.sample_trip_close)
        assertSame(before, nav.state.value)

        tap(R.string.sample_trip_title)
        changeState { it.copy(navigating = true) }
        text(R.string.sample_trip_fictional).assertDoesNotExist()
        text(R.string.sample_trip_title).assertDoesNotExist()
        changeState { it.copy(navigating = false) }
        text(R.string.sample_trip_fictional).assertDoesNotExist()
    }

    @Test fun personalPetNotesStaySeparatePrivateEditableAndRestorableInActualPassengerView() {
        mount(parent = true)
        val before = nav.state.value
        text(R.string.pet_pause_empty).assertDoesNotExist()
        tap(R.string.pet_pause_confirm_parked)
        text(R.string.pet_pause_unknown).performScrollTo().assertIsDisplayed()
        tap(R.string.pet_pause_add)
        field(R.string.pet_pause_label).performScrollTo().performTextInput("Beispiel Wiesenstopp")
        field(R.string.pet_pause_note).performScrollTo().performTextInput("Wasser mitnehmen")
        tap(R.string.pet_pause_save)
        rule.onNodeWithText(rule.activity.getString(R.string.pet_pause_own_note, "Wasser mitnehmen"))
            .performScrollTo().assertIsDisplayed()
        tap(R.string.pet_pause_back_to_list)
        tap(R.string.pet_pause_add)
        field(R.string.pet_pause_label).performScrollTo().performTextInput("Zweiter Musterhalt")
        tap(R.string.pet_pause_save)
        text(R.string.pet_pause_no_note).performScrollTo().assertIsDisplayed()
        tap(R.string.pet_pause_close)
        tap(R.string.pet_pause_confirm_parked)
        tapLiteral("Beispiel Wiesenstopp")
        tap(R.string.pet_pause_edit)
        val note = field(R.string.pet_pause_note).performScrollTo()
        note.performTextClearance()
        note.performTextInput("Nur eigener Hinweis")
        tap(R.string.pet_pause_save)
        rule.onNodeWithText(rule.activity.getString(R.string.pet_pause_own_note, "Nur eigener Hinweis"))
            .performScrollTo().assertIsDisplayed()
        tap(R.string.pet_pause_delete)
        tap(R.string.dlg_cancel)
        assertEquals(2, PetPauseStore(app).load()?.size)
        tap(R.string.pet_pause_delete)
        tap(R.string.pet_pause_delete_confirm)
        val one = PetPauseStore(app).load()!!.single()
        assertEquals("Zweiter Musterhalt", one.label)
        assertEquals("", one.note)
        assertTrue(File(app.noBackupFilesDir, "passenger-pet-pauses.json").isFile)
        assertSame(before, nav.state.value)

        changeState { it.copy(navigating = true) }
        text(R.string.pet_pause_title).assertDoesNotExist()
        changeState { it.copy(navigating = false) }
        text(R.string.pet_pause_unknown).assertDoesNotExist()
        rule.runOnUiThread { app.audience.choose(DeviceAudience.CHILD) }
        text(R.string.pet_pause_title).assertDoesNotExist()
    }

    @Test fun localStorageRejectsStaleEditsAndPreparationRequiresEligibleContext() {
        val store = PetPauseStore(app)
        val entry = PetPause(UUID.randomUUID().toString(), "Musterhalt", "Musterhinweis")
        assertTrue(store.replace(emptyList(), listOf(entry)))
        assertFalse(store.replace(emptyList(), emptyList()))
        assertFalse(store.replace(listOf(entry), listOf(entry.copy(note = "a".repeat(161)))))
        assertEquals(listOf(entry), PetPauseStore(app).load())
        assertFalse(canOpenPetPauses(UiState(parentScreen = true), DeviceAudience.UNKNOWN))
        assertFalse(canOpenPetPauses(UiState(parentScreen = true, speedKmh = 3), DeviceAudience.ADULT))
        assertFalse(canOpenPetPauses(UiState(parentScreen = true, remote = true), DeviceAudience.ADULT))
        assertFalse(canOpenSampleTravel(UiState(settingsScreen = true, kidsScreen = true)))
    }
}
