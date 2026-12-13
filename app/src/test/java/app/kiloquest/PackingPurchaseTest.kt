package app.kiloquest

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.kiloquest.nav.PackCategory
import app.kiloquest.nav.PackItem
import app.kiloquest.nav.PackingBag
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
class PackingPurchaseTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() = AppNetwork.configure { false }

    private val source = PlannedTrip("first", "Fixture", 25_200,
        packed = listOf("ID_PAPERS"), pinnedPacking = listOf("BOOKINGS"),
        packingOrder = listOf("BOOKINGS", "ID_PAPERS"),
        packingBags = listOf(PackingBag("bag", "Bordtasche", listOf("BOOKINGS", "ID_PAPERS"))),
    )
    private val other = PlannedTrip("second", "Another fixture", 25_300, packingToBuy = listOf("ID_PAPERS"))

    private fun fixture(): NavController {
        val app = rule.activity.application
        val prefs = app.getSharedPreferences("kq", Context.MODE_PRIVATE)
        prefs.edit().putString("plans", PlanStore.encode(listOf(source, other))).commit()
        return NavController(app).also { it.showPlans(true); it.openPlan(source.id) }
    }

    @Test fun realPlanMarksProcurementFiltersAndReturnsToOpenNotPacked() {
        val nav = fixture()
        AppNetwork.configure { error("Offline packing must not consult network consent") }
        val count = planPackingChecklist(nav.state.value, source).visibleItems(PackingFilter.OPEN).size
        rule.setContent {
            val state by nav.state.collectAsState()
            KiloQuestTheme { PlansScreen(state, nav) }
        }
        fun label(id: Int) = rule.activity.getString(id)
        fun node(id: Int) = rule.onNodeWithText(label(id))
        fun tapScrolled(id: Int) = node(id).performScrollTo().performClick()
        fun action(id: Int) = rule.onNodeWithContentDescription(rule.activity.getString(id, label(R.string.pack_bookings)))
        action(R.string.packing_purchase_mark_item).performScrollTo().performClick()
        val marked = source.copy(packingToBuy = listOf("BOOKINGS"))
        assertEquals(listOf(marked, other), nav.state.value.plans)
        assertEquals(listOf(marked, other), NavController(rule.activity.application).state.value.plans)
        val counts = rule.onAllNodesWithText(rule.activity.getString(R.string.packing_purchase_departure, 1, count - 1))
        counts.assertCountEquals(2)
        counts.onFirst().performScrollTo()
        tapScrolled(R.string.packing_purchase_filter)
        node(R.string.pack_bookings).assertHasNoClickAction()
        node(R.string.pack_id_papers).assertDoesNotExist()
        rule.onNodeWithText("Bordtasche").performScrollTo().performClick()
        node(R.string.pack_bookings).assertHasNoClickAction()
        action(R.string.packing_purchase_done_item).performScrollTo().performClick()
        node(R.string.packing_bags_filter_empty).performScrollTo()
        tapScrolled(R.string.pack_checklist_unpacked_only)
        node(R.string.pack_bookings).assertIsOff()
        assertEquals(listOf(source, other), nav.state.value.plans)
        assertEquals(listOf(source, other), NavController(rule.activity.application).state.value.plans)
    }

    @Test fun legacyConflictSeasonalAndStaleActionsNeverSetPacked() {
        val old = PlanStore.decode("""[{"id":"old","name":"Old","startDay":10}]""").single()
        assertTrue(old.packingToBuy.isEmpty())
        val raw = source.copy(packingToBuy = listOf("ID_PAPERS", "ID_PAPERS", "UNKNOWN", "TENT_GEAR"))
        val recovered = PlanStore.decode(PlanStore.encode(listOf(raw))).single()
        assertEquals(listOf("ID_PAPERS", "TENT_GEAR"), recovered.packingToBuy)
        assertTrue(recovered.packed.isEmpty())
        assertTrue(TripOps.duplicate(recovered, "copy", 10, "Copy").packingToBuy.isEmpty())
        assertTrue(TripOps.returnTrip(recovered, "back", 20, "Return").packingToBuy.isEmpty())

        val checklist = PackingChecklist(listOf(PackItem.ID_PAPERS, PackItem.BOOKINGS), recovered.packed,
            recovered.packingOrder, recovered.packingToBuy)
        assertEquals(listOf(PackItem.ID_PAPERS), checklist.visibleItems(PackingFilter.TO_BUY))
        assertEquals(listOf(PackItem.BOOKINGS), checklist.visibleItems(PackingFilter.OPEN))
        assertEquals(PackingCategoryProgress(0, 2), checklist.categoryProgress(PackCategory.DOCUMENTS))
        assertEquals("BOOKINGS", checklist.openItemsText { it.name })
        assertFalse(checklist.allPacked)

        val nav = fixture()
        assertFalse(nav.setPackingPurchase(other.id, PackItem.BOOKINGS, true))
        assertFalse(nav.setPackingPurchase(source.id, PackItem.ID_PAPERS, true))
        assertFalse(nav.setPackingPurchase(source.id, PackItem.TENT_GEAR, true))
        val olderUndo = requireNotNull(nav.togglePacked(source.id, PackItem.ID_PAPERS, true))
        assertTrue(nav.setPackingPurchase(source.id, PackItem.ID_PAPERS, true))
        assertNull(nav.togglePacked(source.id, PackItem.ID_PAPERS, false))
        nav.undoPacked(source.id, olderUndo)
        assertTrue(nav.state.value.plans.first().packed.isEmpty())
        assertTrue(nav.setPackingPurchase(source.id, PackItem.ID_PAPERS, false))
        nav.undoPacked(source.id, olderUndo)
        assertTrue(nav.state.value.plans.first().packed.isEmpty())
        nav.openPlan(other.id)
        assertFalse(nav.setPackingPurchase(source.id, PackItem.BOOKINGS, true))
        assertEquals(other, nav.state.value.plans.last())
    }
}
