package app.kiloquest

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kiloquest.nav.PackCategory
import app.kiloquest.nav.PackItem
import app.kiloquest.nav.PackingSymbol
import app.kiloquest.nav.PlanStay
import app.kiloquest.nav.PlanStore
import app.kiloquest.nav.PlannedTrip
import app.kiloquest.nav.TripOps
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
@Config(sdk = [34], application = Application::class, qualifiers = "de-rDE-w360dp-h800dp-port-notnight-mdpi")
class PackingDetailsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() = AppNetwork.configure { false }
    private val source = PlannedTrip(
        "first", "Reise A", 25_200,
        stays = listOf(PlanStay("Nordhalt", 50.0, 3.0, 25_202), PlanStay("Südhalt", 50.1, 3.1, 25_205)),
        packed = listOf("MEDICINE"),
    )
    private val other = PlannedTrip("second", "Andere Reise", 25_300)

    private fun fixture(trip: PlannedTrip = source): NavController {
        val app = rule.activity.application
        val prefs = app.getSharedPreferences("kq", Context.MODE_PRIVATE)
        prefs.edit().putString("plans", PlanStore.encode(listOf(trip, other))).commit()
        val nav = NavController(app).also { it.showPlans(true); it.openPlan(trip.id) }
        AppNetwork.configure { error("Offline packing must not consult network consent") }
        rule.setContent {
            val state by nav.state.collectAsState()
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                KiloQuestTheme { PlansScreen(state, nav) }
            }
        }
        return nav
    }

    private fun str(id: Int, vararg args: Any) = rule.activity.getString(id, *args)
    private fun click(id: Int) = rule.onNodeWithText(str(id)).performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
    private fun current(nav: NavController) = nav.state.value.plans.first()

    @Test fun ownItemSymbolPersistsAndDoesNotMutateOtherPackingFields() {
        val nav = fixture()
        click(R.string.packing_detail_custom)
        click(R.string.packing_custom_add)
        rule.onNodeWithText(str(R.string.packing_custom_name)).performScrollTo().performTextInput("Badeschuhe")
        rule.onNodeWithText("●  ${str(R.string.packing_symbol_water)}").performScrollTo().performClick()
        click(R.string.packing_custom_save)
        val custom = current(nav).customPacking.single()
        assertEquals("Badeschuhe", custom.label)
        assertEquals(PackingSymbol.WATER.name, custom.symbol)
        assertEquals(source, current(nav).copy(customPacking = emptyList()))
        rule.onNodeWithContentDescription(str(R.string.packing_symbol_water)).assertExists()
        rule.onNodeWithText("Badeschuhe").performScrollTo().performClick()
        assertTrue(current(nav).customPacking.single().packed)
        click(R.string.packing_custom_symbol)
        click(R.string.packing_symbol_none)
        assertEquals(custom.copy(packed = true, symbol = null), current(nav).customPacking.single())
        assertEquals(listOf(current(nav), other), NavController(rule.activity.application).state.value.plans)
    }

    @Test fun assignmentStaysWithTheSameStopAndDeletedStopDoesNotReattach() {
        val nav = fixture()
        click(R.string.packing_detail_need)
        click(R.string.packing_detail_choose)
        rule.onAllNodesWithText(str(R.string.pack_trash_bags)).get(0).performScrollTo().performClick()
        val dayText = dateText(source.stays[0].checkInDay)
        rule.onNodeWithText(str(R.string.packing_need_pick_stay, 1, "Nordhalt", dayText))
            .performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        val assigned = current(nav)
        val stable = assigned.stays.first().packingId
        assertNotNull(stable)
        assertEquals(stable, assigned.packingNotes.getValue(PackItem.TRASH_BAGS.name).firstNeedStayId)
        rule.runOnIdle {
            nav.changePlanStay(0) { it.copy(checkInDay = it.checkInDay + 4) }
            nav.updatePlan { it.copy(stays = it.stays.reversed()) }
        }
        val relocated = current(nav).stays[1]
        assertEquals(stable, relocated.packingId)
        rule.onAllNodesWithText(str(R.string.packing_need_stay, "Nordhalt", dateText(relocated.checkInDay)))[0].assertExists()
        rule.runOnIdle { nav.clearPlanStay(1) }
        rule.onAllNodesWithText(str(R.string.packing_need_unresolved))[0].assertExists()
        assertEquals(stable, current(nav).packingNotes.getValue(PackItem.TRASH_BAGS.name).firstNeedStayId)
        assertFalse(nav.editPackingDetails(assigned) { packingEditExpiry(it, "TRASH_BAGS", 25_202) })
        assertEquals(other, nav.state.value.plans[1])
    }

    @Test
    @Config(qualifiers = "en-rUS-w360dp-h800dp-port-notnight-mdpi")
    fun voluntaryDatesHaveNoDepartureGuessAndOnlySelectedNotesAreCopied() {
        val bagNote = packingEditExpiry(source, "TRASH_BAGS", source.startDay - 1)!!
        val initial = packingEditExpiry(bagNote, "MEDICINE", source.startDay + 1)!!
        val nav = fixture(initial)
        val date = dateText(source.startDay - 1)
        rule.onNodeWithText("${str(R.string.pack_trash_bags)}: ${str(R.string.packing_expiry_unknown, date)}").assertExists()
        rule.onNodeWithText(str(R.string.packing_expiry_confirm_departure, dateText(source.startDay)))
            .performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        rule.onNodeWithText("${str(R.string.pack_trash_bags)}: ${str(R.string.packing_expiry_before, date)}").assertExists()
        click(R.string.packing_detail_expiry)
        click(R.string.packing_expiry_copy_choose)
        val select = rule.onNodeWithText("${str(R.string.pack_trash_bags)}: $date")
        select.performScrollTo().performClick()
        click(R.string.packing_expiry_copy_selected)
        lateinit var copied: String
        rule.runOnIdle {
            copied = rule.activity.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text.toString()
        }
        assertEquals("${str(R.string.pack_trash_bags)}: $date", copied)
        click(R.string.packing_detail_choose)
        rule.onAllNodesWithText(str(R.string.pack_trash_bags))[0].performScrollTo().performClick()
        click(R.string.packing_expiry_clear)
        assertNull(current(nav).packingNotes["TRASH_BAGS"])
        assertEquals(source.packed, current(nav).packed)
    }

    @Test fun pickerCreatesAnOptionalDateAndDefaultOpenCopyNeverContainsIt() {
        val nav = fixture()
        click(R.string.packing_detail_expiry)
        click(R.string.packing_detail_choose)
        rule.onAllNodesWithText(str(R.string.pack_trash_bags))[0].performScrollTo().performClick()
        val date = dateText(source.startDay)
        val picker = rule.onNodeWithText("${str(R.string.packing_expiry_valid_through)}: $date")
        picker.performScrollTo().performClick()
        rule.onNodeWithText(str(R.string.dlg_cancel)).performClick()
        assertTrue(current(nav).packingNotes.isEmpty())
        picker.performScrollTo().performClick()
        rule.onNodeWithText(str(R.string.dlg_ok)).performClick()
        assertEquals(source.startDay, current(nav).packingNotes["TRASH_BAGS"]?.validThroughDay)
        click(R.string.pack_checklist_copy_open)
        lateinit var copied: String
        rule.runOnIdle {
            copied = rule.activity.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text.toString()
        }
        assertTrue(copied.lines().contains(str(R.string.pack_trash_bags)))
        assertFalse(copied.contains(date))
        assertEquals(other, nav.state.value.plans[1])
    }

    @Test fun copiesAndLegacySerializationDoNotInventDatesOrTransferNotes() {
        val own = packingAddCustom(source, "  Thermos  ", PackCategory.CAR, PackingSymbol.WATER)!!
        val withNotes = packingEditExpiry(own, own.customPacking.single().id, source.startDay)!!.copy(packingDepartureConfirmed = true)
        assertEquals(withNotes, PlanStore.decode(PlanStore.encode(listOf(withNotes))).single())
        assertEquals(PackingExpiry.ON_OR_AFTER, packingExpiry(withNotes, source.startDay))
        assertEquals(PackingExpiry.UNKNOWN, packingExpiry(source, source.startDay))
        assertNull(packingEditNeed(source, "TRASH_BAGS", PackingNeedEdit.Day(source.startDay - 1)))
        assertNull(packingAddCustom(source, "  ", PackCategory.CAR, null))
        assertEquals(PlannedTrip("x", "X", 25_200), PlanStore.decode("""[{"id":"x","name":"X","startDay":25200}]""").single())
        for (copy in listOf(TripOps.duplicate(withNotes, "x", 30_000, "copy"), TripOps.returnTrip(withNotes, "x", 30_000, "return"))) {
            assertFalse(copy.packingDepartureConfirmed)
            assertTrue(copy.packingNotes.isEmpty())
            assertTrue(copy.customPacking.isEmpty())
        }
    }
}
