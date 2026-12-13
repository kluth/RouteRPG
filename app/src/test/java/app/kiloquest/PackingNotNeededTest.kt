package app.kiloquest

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.kiloquest.nav.PackCategory
import app.kiloquest.nav.PackItem
import app.kiloquest.nav.PackingBag
import app.kiloquest.nav.PackingQuantity
import app.kiloquest.nav.PackingRole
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
@Config(sdk = [34], application = Application::class, qualifiers = "de-rDE-w390dp-h844dp-port-notnight-mdpi")
class PackingNotNeededTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() = AppNetwork.configure { false }

    private val source = PlannedTrip(
        "first", "Fixture", 25_200,
        packed = listOf("ID_PAPERS"), pinnedPacking = listOf("ID_PAPERS", "BOOKINGS"),
        packingOrder = listOf("BOOKINGS", "ID_PAPERS"),
        packingBags = listOf(PackingBag("bag", "Bordtasche", listOf("BOOKINGS", "ID_PAPERS"))),
        packingToBuy = listOf("INSURANCE_CARD"), packingQuantities = mapOf("BOOKINGS" to PackingQuantity(2, 1)),
        packingRoles = mapOf("BOOKINGS" to PackingRole.ADULTS.name),
    )
    private val other = PlannedTrip("second", "Another fixture", 25_300, packingNotNeeded = listOf("BOOKINGS", "TENT_GEAR"))

    private fun fixture(): NavController {
        val app = rule.activity.application
        val prefs = app.getSharedPreferences("kq", Context.MODE_PRIVATE)
        prefs.edit().putString("plans", PlanStore.encode(listOf(source, other))).commit()
        return NavController(app).also { it.showPlans(true); it.openPlan(source.id) }
    }

    private fun label(id: Int) = rule.activity.getString(id)
    private fun node(id: Int) = rule.onNodeWithText(label(id))
    private fun action(actionId: Int, itemId: Int) = rule.onNodeWithContentDescription(
        rule.activity.getString(R.string.packing_not_needed_action_item, label(actionId), label(itemId)),
    )

    @Test fun realPlanKeepsNotNeededSeparateAndRestoresExistingPackedPartialAndPurchaseState() {
        val nav = fixture()
        AppNetwork.configure { error("Offline packing must not consult network consent") }
        val originalTotal = planPackingChecklist(nav.state.value, source).totalCount
        rule.setContent {
            val state by nav.state.collectAsState()
            KiloQuestTheme { PlansScreen(state, nav) }
        }
        node(R.string.packing_not_needed_filter).assertDoesNotExist()
        for (item in listOf(R.string.pack_id_papers, R.string.pack_bookings, R.string.pack_insurance_card)) {
            action(R.string.packing_not_needed_mark, item).performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        }
        val marked = source.copy(packingNotNeeded = listOf("ID_PAPERS", "BOOKINGS", "INSURANCE_CARD"))
        assertEquals(listOf(marked, other), nav.state.value.plans)
        assertEquals(listOf(marked, other), NavController(rule.activity.application).state.value.plans)
        rule.onNodeWithText(rule.activity.getString(R.string.plan_pack_progress, 0, originalTotal - 3)).performScrollTo()
        rule.onNodeWithText(rule.activity.resources.getQuantityString(R.plurals.packing_not_needed_summary, 3, 3)).performScrollTo()
        node(R.string.pack_checklist_unpacked_only).performScrollTo().performClick()
        node(R.string.pack_bookings).assertDoesNotExist()
        node(R.string.pack_checklist_packed_only).performScrollTo().performClick()
        node(R.string.pack_id_papers).assertDoesNotExist()
        node(R.string.packing_purchase_filter).performScrollTo().performClick()
        node(R.string.pack_insurance_card).assertDoesNotExist()
        node(R.string.packing_not_needed_filter).performScrollTo().performClick()
        node(R.string.packing_not_needed_section).performScrollTo()
        node(R.string.pack_id_papers).performScrollTo().assertHasNoClickAction()
        node(R.string.pack_bookings).performScrollTo().assertHasNoClickAction()
        node(R.string.pack_insurance_card).performScrollTo().assertHasNoClickAction()
        rule.onNodeWithText("Bordtasche").performScrollTo().performClick()
        node(R.string.pack_insurance_card).assertDoesNotExist()
        for (item in listOf(R.string.pack_id_papers, R.string.pack_bookings)) {
            action(R.string.packing_not_needed_restore, item).performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        }
        node(R.string.packing_bags_filter_empty).performScrollTo()
        node(R.string.packing_bags_all).performScrollTo().performClick()
        action(R.string.packing_not_needed_restore, R.string.pack_insurance_card)
            .performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        node(R.string.packing_not_needed_filter_empty).performScrollTo()
        node(R.string.pack_checklist_filter_all).performScrollTo().performClick()
        node(R.string.pack_id_papers).performScrollTo().assertIsOn()
        rule.onNodeWithText(rule.activity.getString(R.string.packing_quantity_progress, 1, 2)).performScrollTo()
        node(R.string.packing_purchase_status).performScrollTo()
        assertEquals(listOf(source, other), nav.state.value.plans)

        rule.runOnIdle { nav.openPlan(other.id) }
        node(R.string.packing_not_needed_filter).performScrollTo().performClick()
        node(R.string.pack_bookings).performScrollTo().assertHasNoClickAction()
        node(R.string.pack_id_papers).assertDoesNotExist()
        node(R.string.packing_not_needed_not_suggested).performScrollTo()
        action(R.string.packing_not_needed_restore, R.string.pack_tent_gear).performScrollTo().performClick()
        node(R.string.pack_tent_gear).assertDoesNotExist()
        node(R.string.pack_checklist_filter_all).performScrollTo().performClick()
        node(R.string.pack_tent_gear).assertDoesNotExist() // clearing a marker does not create a suggestion
        assertEquals(listOf(source, other.copy(packingNotNeeded = listOf("BOOKINGS"))),
            NavController(rule.activity.application).state.value.plans)
    }

    @Test fun projectionFallbackCopyAndStaleActionsKeepExclusionIndependent() {
        val legacy = PlanStore.decode("""[{"id":"old","name":"Old","startDay":10}]""").single()
        assertTrue(legacy.packingNotNeeded.isEmpty())
        val raw = source.copy(packingNotNeeded = listOf("ID_PAPERS", "ID_PAPERS", "UNKNOWN", "TENT_GEAR"))
        val recovered = PlanStore.decode(PlanStore.encode(listOf(raw))).single()
        assertEquals(listOf("ID_PAPERS", "TENT_GEAR"), recovered.packingNotNeeded)
        assertEquals(source.packed, recovered.packed)
        assertTrue(TripOps.duplicate(recovered, "copy", 10, "Copy").packingNotNeeded.isEmpty())
        assertTrue(TripOps.returnTrip(recovered, "back", 20, "Return").packingNotNeeded.isEmpty())
        val all = listOf(PackItem.ID_PAPERS, PackItem.BOOKINGS, PackItem.INSURANCE_CARD)
        val checklist = PackingChecklist(all, recovered.packed, recovered.packingOrder, recovered.packingToBuy,
            recovered.packingQuantities, recovered.packingNotNeeded)
        assertEquals(listOf(PackItem.BOOKINGS), checklist.visibleItems(PackingFilter.OPEN))
        assertEquals(listOf(PackItem.INSURANCE_CARD), checklist.visibleItems(PackingFilter.TO_BUY))
        assertEquals(listOf(PackItem.ID_PAPERS), checklist.sections(PackingFilter.ALL, recovered.pinnedPacking).notNeeded)
        assertEquals(listOf(PackItem.ID_PAPERS, PackItem.TENT_GEAR), checklist.visibleItems(PackingFilter.NOT_NEEDED))
        assertEquals(1, checklist.notNeededCount)
        assertEquals(2, checklist.recordedNotNeededCount)
        assertEquals(listOf(PackItem.BOOKINGS), checklist.sections(PackingFilter.ALL, recovered.pinnedPacking, setOf("BOOKINGS")).pinned)
        assertFalse(checklist.isPacked(PackItem.ID_PAPERS))
        assertEquals("BOOKINGS", checklist.openItemsText { it.name })
        assertEquals(PackingCategoryProgress(0, 2), checklist.categoryProgress(PackCategory.DOCUMENTS))
        val noneNeeded = PackingChecklist(all, recovered.packed, notNeededNames = all.map { it.name })
        assertEquals(0, noneNeeded.totalCount)
        assertEquals(0, noneNeeded.packedCount)
        assertFalse(noneNeeded.allPacked)
        assertEquals(3, noneNeeded.sections(PackingFilter.NOT_NEEDED, emptyList()).notNeeded.size)

        val nav = fixture()
        assertFalse(nav.setPackingNotNeeded(other.id, PackItem.BOOKINGS, expected = true, notNeeded = false))
        assertFalse(nav.setPackingNotNeeded(source.id, PackItem.TENT_GEAR, expected = false, notNeeded = true))
        val undo = requireNotNull(nav.togglePacked(source.id, PackItem.ID_PAPERS, true))
        assertTrue(nav.setPackingNotNeeded(source.id, PackItem.ID_PAPERS, expected = false, notNeeded = true))
        assertFalse(nav.setPackingNotNeeded(source.id, PackItem.ID_PAPERS, expected = false, notNeeded = true))
        assertNull(nav.togglePacked(source.id, PackItem.ID_PAPERS, false))
        assertFalse(nav.setPackingPurchase(source.id, PackItem.ID_PAPERS, true))
        assertFalse(nav.setPackingQuantity(source.id, PackItem.ID_PAPERS, PackingQuantity(1, 0), 2, 1))
        assertTrue(nav.setPackingQuantity(source.id, PackItem.BOOKINGS, PackingQuantity(2, 1), 3, 1))
        val moved = listOf(source.packingBags.single().copy(items = listOf("BOOKINGS")),
            PackingBag("other-bag", "Handtasche", listOf("ID_PAPERS")))
        assertTrue(nav.savePackingPins(source.id, source.pinnedPacking, source.pinnedPacking.reversed()))
        assertTrue(nav.savePackingBags(source.id, source.packingBags, moved))
        val stillExcluded = nav.state.value.plans.first()
        assertEquals(listOf("ID_PAPERS"), stillExcluded.packingNotNeeded)
        assertEquals(PackingQuantity(3, 1), stillExcluded.packingQuantities["BOOKINGS"])
        assertEquals(source.pinnedPacking.reversed(), stillExcluded.pinnedPacking)
        val changed = planPackingChecklist(nav.state.value, stillExcluded)
        val applicable = changed.visibleItems(PackingFilter.ALL)
        val oldBag = packingBagScope("bag", moved, applicable)
        val updatedBag = packingBagScope("other-bag", moved, applicable)
        assertTrue(changed.sections(PackingFilter.NOT_NEEDED, stillExcluded.pinnedPacking, oldBag).notNeeded.isEmpty())
        assertEquals(listOf(PackItem.ID_PAPERS),
            changed.sections(PackingFilter.NOT_NEEDED, stillExcluded.pinnedPacking, updatedBag).notNeeded)
        assertTrue(changed.sections(PackingFilter.OPEN, stillExcluded.pinnedPacking, updatedBag).pinned.isEmpty())
        assertTrue(nav.setPackingNotNeeded(source.id, PackItem.ID_PAPERS, expected = true, notNeeded = false))
        nav.undoPacked(source.id, undo)
        assertTrue(nav.state.value.plans.first().packed.isEmpty())
        assertEquals(other, nav.state.value.plans.last())
    }
}
