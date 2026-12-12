package app.kiloquest

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.kiloquest.nav.PackItem
import app.kiloquest.nav.PlanStore
import app.kiloquest.nav.PlannedTrip
import app.kiloquest.nav.TripOps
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
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
class PackingPinsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val first = PlannedTrip("first", "Fixture one", 25_200)
    private val second = PlannedTrip("second", "Fixture two", 25_300, packed = listOf("MEDICINE"))

    private fun fixture(): NavController {
        val app = rule.activity.application
        val prefs = app.getSharedPreferences("kq", Context.MODE_PRIVATE)
        prefs.edit().putString("plans", PlanStore.encode(listOf(first, second))).commit()
        return NavController(app).also { it.openPlan(first.id) }
    }

    @Test fun realPackingSectionCommitsOnlyOnSaveAndNeverDuplicatesOrChecksPinnedRows() {
        val nav = fixture()
        rule.setContent {
            val state by nav.state.collectAsState()
            val plan = state.plans.first { it.id == first.id }
            KiloQuestTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    PackingSection(nav, plan, planPackingChecklist(state, plan))
                }
            }
        }
        fun label(id: Int) = rule.activity.getString(id)
        fun tap(id: Int) = rule.onNodeWithText(label(id)).performClick()
        fun chooseItem() = rule.onAllNodesWithText(label(R.string.pack_id_papers)).onLast().performScrollTo().performClick()
        tap(R.string.pack_pins_action)
        chooseItem().assertIsOn()
        tap(R.string.pack_pins_cancel)
        assertEquals(first, nav.state.value.plans.first())
        assertEquals(second, nav.state.value.plans.last())

        tap(R.string.pack_pins_action)
        chooseItem().assertIsOn()
        tap(R.string.pack_pins_save)
        rule.onAllNodesWithText(label(R.string.pack_id_papers)).assertCountEquals(1)
        rule.onNodeWithText(label(R.string.pack_pins_title)).assertIsDisplayed()
        rule.onNodeWithText(label(R.string.pack_id_papers)).assertIsOff()
        val saved = first.copy(pinnedPacking = listOf("ID_PAPERS"))
        assertEquals(listOf(saved, second), nav.state.value.plans)
        assertEquals(listOf(saved, second), NavController(rule.activity.application).state.value.plans)

        tap(R.string.pack_checklist_unpacked_only)
        rule.onAllNodesWithText(label(R.string.pack_id_papers)).assertCountEquals(1)
        tap(R.string.pack_id_papers)
        rule.onNodeWithText(label(R.string.pack_id_papers)).assertDoesNotExist()
        tap(R.string.pack_checklist_filter_all)
        rule.onNodeWithText(label(R.string.pack_id_papers)).assertIsOn()
    }

    @Test fun controllerRejectsStaleWrongTripDuplicateOverflowOrUnavailableSelectionAndCopiesOmitPins() {
        val nav = fixture()
        val pin = listOf("ID_PAPERS")
        assertFalse(nav.savePackingPins(second.id, emptyList(), pin))
        assertFalse(nav.savePackingPins(first.id, emptyList(), listOf("TENT_GEAR")))
        assertFalse(nav.savePackingPins(first.id, emptyList(), listOf("BOGUS")))
        assertFalse(nav.savePackingPins(first.id, emptyList(), pin + pin))
        assertFalse(nav.savePackingPins(first.id, emptyList(), PackItem.entries.take(5).map { it.name }))
        assertTrue(nav.savePackingPins(first.id, emptyList(), pin))
        assertFalse(nav.savePackingPins(first.id, emptyList(), listOf("MEDICINE")))
        val saved = nav.state.value.plans.first().copy(packed = pin)
        assertEquals(emptyList<String>(), TripOps.returnTrip(saved, "return", 25_300, "Return").pinnedPacking)
        assertEquals(emptyList<String>(), TripOps.duplicate(saved, "copy", 25_300, "copy").pinnedPacking)
        assertEquals(emptyList<String>(), TripOps.duplicate(saved, "copy", 25_300, "copy").packed)
        assertTrue(nav.savePackingPins(first.id, pin, emptyList()))
        assertEquals(listOf(first, second), nav.state.value.plans)
    }

    @Test fun visibleProjectionKeepsProgressAndCopyContentWithoutDuplicatePinsAndOldJsonDefaultsEmpty() {
        val list = listOf(PackItem.ID_PAPERS, PackItem.MEDICINE, PackItem.CHARGERS)
        val checklist = PackingChecklist(list, listOf("MEDICINE"))
        val pins = listOf("MEDICINE", "MEDICINE", "CHARGERS", "NOT_A_KEY")
        assertEquals(listOf(PackItem.MEDICINE, PackItem.CHARGERS), checklist.sections(PackingFilter.ALL, pins).pinned)
        assertEquals(listOf(PackItem.CHARGERS), checklist.sections(PackingFilter.OPEN, pins).pinned)
        assertEquals(listOf(PackItem.ID_PAPERS), checklist.sections(PackingFilter.ALL, pins).grouped.values.flatten())
        assertEquals("ID_PAPERS\nCHARGERS", checklist.openItemsText { it.name })
        assertEquals(1, checklist.packedCount)
        assertEquals(emptyList<String>(), PlanStore.decode("""[{"id":"old","name":"Old","startDay":10}]""").single().pinnedPacking)
    }
}
