package app.kiloquest

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.kiloquest.nav.PackCategory
import app.kiloquest.nav.PackItem
import app.kiloquest.nav.PackingBag
import app.kiloquest.nav.PackingQuantity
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
class PackingQuantityTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() = AppNetwork.configure { false }
    private val source = PlannedTrip("first", "Fixture", 25_200,
        packed = listOf("ID_PAPERS"), pinnedPacking = listOf("BOOKINGS"),
        packingOrder = listOf("BOOKINGS", "ID_PAPERS"), packingToBuy = listOf("INSURANCE_CARD"),
        packingBags = listOf(PackingBag("bag", "Bordtasche", listOf("BOOKINGS", "ID_PAPERS"))),
    )
    private val other = PlannedTrip("second", "Another fixture", 25_300, packed = listOf("BOOKINGS"))

    private fun fixture(): NavController {
        val app = rule.activity.application
        val prefs = app.getSharedPreferences("kq", Context.MODE_PRIVATE)
        prefs.edit().putString("plans", PlanStore.encode(listOf(source, other))).commit()
        return NavController(app).also { it.showPlans(true); it.openPlan(source.id) }
    }

    @Test fun actualPlanCountsOnlyOnTargetAndReturnsToBinaryAtOne() {
        val nav = fixture()
        AppNetwork.configure { error("Offline packing must not consult network consent") }
        rule.setContent {
            val state by nav.state.collectAsState()
            KiloQuestTheme { PlansScreen(state, nav) }
        }
        fun label(id: Int) = rule.activity.getString(id)
        fun node(id: Int) = rule.onNodeWithText(label(id))
        fun tapScrolled(id: Int) = node(id).performScrollTo().performClick()
        fun action(id: Int) = rule.onNodeWithContentDescription(
            rule.activity.getString(R.string.packing_quantity_action_item, label(id), label(R.string.pack_bookings))
        )
        fun tap(id: Int) = action(id).performScrollTo().performClick()
        val key = PackItem.BOOKINGS.name

        node(R.string.pack_bookings).assertIsOff()
        tap(R.string.packing_quantity_edit)
        tap(R.string.packing_quantity_more_target)
        tap(R.string.packing_quantity_more_packed)
        val partial = source.copy(packingQuantities = mapOf(key to PackingQuantity(2, 1)))
        assertEquals(listOf(partial, other), nav.state.value.plans)
        assertEquals(listOf(partial, other), NavController(rule.activity.application).state.value.plans)
        val checklist = planPackingChecklist(nav.state.value, partial)
        assertEquals(1, checklist.categoryProgress(PackCategory.DOCUMENTS).packedCount)
        assertTrue(PackItem.BOOKINGS in checklist.visibleItems(PackingFilter.OPEN))
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.packing_purchase_mark_item, label(R.string.pack_bookings)))
            .assertDoesNotExist()
        rule.onNodeWithText(rule.activity.getString(R.string.packing_quantity_progress, 1, 2)).performScrollTo()
        tap(R.string.packing_quantity_more_packed)
        val complete = partial.copy(packed = source.packed + key, packingQuantities = mapOf(key to PackingQuantity(2, 2)))
        assertEquals(listOf(complete, other), nav.state.value.plans)
        action(R.string.packing_quantity_more_packed).assertIsNotEnabled()
        tapScrolled(R.string.pack_checklist_packed_only)
        rule.onNodeWithText(rule.activity.getString(R.string.packing_quantity_progress, 2, 2)).performScrollTo()
        tap(R.string.packing_quantity_less_packed)
        node(R.string.pack_bookings).assertDoesNotExist()
        tapScrolled(R.string.pack_checklist_filter_all)
        tap(R.string.packing_quantity_edit)
        tap(R.string.packing_quantity_less_target)
        assertEquals(listOf(source.copy(packed = source.packed + key), other), nav.state.value.plans)
        assertEquals(listOf(source.copy(packed = source.packed + key), other), NavController(rule.activity.application).state.value.plans)
    }

    @Test fun compatibilityConflictsAndUndoNeverCreatePackedPieces() {
        val legacy = PlanStore.decode("""[{"id":"old","name":"Old","startDay":10,"packed":["ID_PAPERS"]}]""").single()
        assertTrue(legacy.packingQuantities.isEmpty())
        assertEquals(PackingQuantity(1, 1), PackingChecklist(listOf(PackItem.ID_PAPERS), legacy.packed).quantity(PackItem.ID_PAPERS))
        val bad = source.copy(packingQuantities = mapOf(
            "INSURANCE_CARD" to PackingQuantity(3, 3),
            "BOOKINGS" to PackingQuantity(3, -5),
            "UNKNOWN" to PackingQuantity(5, 1),
        ))
        val restored = PlanStore.decode(PlanStore.encode(listOf(bad))).single()
        assertEquals(mapOf("INSURANCE_CARD" to PackingQuantity(3, 0), "BOOKINGS" to PackingQuantity(3, 0)), restored.packingQuantities)
        assertEquals(source.packed, restored.packed)
        assertTrue(TripOps.duplicate(restored, "new", restored.startDay, "Copy").packingQuantities.isEmpty())
        assertTrue(TripOps.returnTrip(restored, "new", restored.startDay, "Return").packingQuantities.isEmpty())

        val nav = fixture()
        val undo = requireNotNull(nav.togglePacked(source.id, PackItem.BOOKINGS, false))
        assertTrue(nav.setPackingQuantity(source.id, PackItem.BOOKINGS, PackingQuantity(1, 1), 2, 1))
        nav.undoPacked(source.id, undo)
        assertEquals(PackingQuantity(2, 1), nav.state.value.plans.first().packingQuantities["BOOKINGS"])
        assertNull(nav.togglePacked(source.id, PackItem.BOOKINGS, false))
        assertFalse(nav.setPackingPurchase(source.id, PackItem.BOOKINGS, true))
        assertFalse(nav.setPackingQuantity(source.id, PackItem.INSURANCE_CARD, PackingQuantity(1, 0), 2, 0))
        assertFalse(nav.setPackingQuantity(other.id, PackItem.BOOKINGS, PackingQuantity(1, 1), 2, 1))
        assertFalse(nav.setPackingQuantity(source.id, PackItem.BOOKINGS, PackingQuantity(1, 0), 4, 0))
    }
}
