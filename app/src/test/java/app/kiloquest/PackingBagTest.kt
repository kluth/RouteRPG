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
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.kiloquest.nav.PackCategory
import app.kiloquest.nav.PackItem
import app.kiloquest.nav.PackingBag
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
class PackingBagTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val source = PlannedTrip("first", "Fixture", 25_200,
        packed = listOf("ID_PAPERS"), pinnedPacking = listOf("ID_PAPERS"), packingOrder = listOf("BOOKINGS", "ID_PAPERS"))
    private val other = PlannedTrip("second", "Another fixture", 25_300)

    private fun fixture(): NavController {
        val app = rule.activity.application
        val prefs = app.getSharedPreferences("kq", Context.MODE_PRIVATE)
        prefs.edit().putString("plans", PlanStore.encode(listOf(source, other))).commit()
        return NavController(app).also { it.openPlan(source.id) }
    }

    @Test fun realPackingSectionCreatesFiltersAndDissolvesBagWithoutChangingItemOrHaken() {
        val nav = fixture()
        rule.setContent {
            val state by nav.state.collectAsState()
            val plan = state.plans.first { it.id == source.id }
            KiloQuestTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    PackingSection(nav, plan, planPackingChecklist(state, plan))
                }
            }
        }
        fun label(id: Int) = rule.activity.getString(id)
        fun node(id: Int) = rule.onNodeWithText(label(id))
        fun tapScrolled(id: Int) = node(id).performScrollTo().performClick()
        fun createDraft() {
            tapScrolled(R.string.packing_bags_title)
            node(R.string.packing_bags_name).performScrollTo().performTextInput("Fixture bag")
            tapScrolled(R.string.packing_bags_add)
            rule.onAllNodesWithText(label(R.string.pack_id_papers)).onFirst().performScrollTo().performClick()
        }
        createDraft()
        tapScrolled(R.string.packing_bags_cancel)
        assertEquals(source, nav.state.value.plans.first())
        createDraft()
        tapScrolled(R.string.packing_bags_save)
        val saved = nav.state.value.plans.first()
        assertEquals(listOf("ID_PAPERS"), saved.packingBags.single().items)
        assertEquals(listOf(saved, other), NavController(rule.activity.application).state.value.plans)

        rule.onNodeWithText("Fixture bag").performScrollTo().performClick()
        node(R.string.pack_id_papers).assertIsOn()
        node(R.string.pack_bookings).assertDoesNotExist()
        tapScrolled(R.string.packing_bags_unassigned)
        node(R.string.pack_id_papers).assertDoesNotExist()
        node(R.string.pack_bookings).performScrollTo()
        tapScrolled(R.string.packing_bags_title)
        tapScrolled(R.string.packing_bags_remove)
        tapScrolled(R.string.packing_bags_save)
        assertEquals(listOf(source, other), nav.state.value.plans)
        rule.onAllNodesWithText(label(R.string.pack_id_papers)).assertCountEquals(1)
        node(R.string.pack_id_papers).assertIsOn()
    }

    @Test fun limitsStableAssignmentAndLegacyStorage() {
        val nav = fixture()
        val a = PackingBag("bag-1", "First bag", listOf("ID_PAPERS"))
        val b = PackingBag("bag-2", "Second bag")
        val duplicate = b.copy(id = "bag-3", name = "first BAG")
        assertNull(packingBagName("x".repeat(33)))
        assertNull(packingBagName("hidden\u202ename"))
        assertEquals("One bag", packingBagName("  One   bag  "))
        assertFalse(nav.savePackingBags(source.id, emptyList(), listOf(a, duplicate)))
        assertFalse(nav.savePackingBags(source.id, emptyList(), listOf(a, b.copy(items = a.items))))
        assertFalse(nav.savePackingBags(source.id, emptyList(), listOf(b.copy(items = listOf("TENT_GEAR")))))
        assertFalse(nav.savePackingBags(other.id, emptyList(), listOf(a)))
        assertTrue(nav.savePackingBags(source.id, emptyList(), listOf(a, b)))
        val moved = togglePackingBagItem(listOf(a, b), b.id, PackItem.ID_PAPERS)
        assertEquals(listOf(a.copy(items = emptyList()), b.copy(items = a.items)), moved)
        assertTrue(nav.savePackingBags(source.id, listOf(a, b), moved))
        assertFalse(nav.savePackingBags(source.id, listOf(a, b), emptyList()))
        val saved = nav.state.value.plans.first()
        assertEquals(source.packed, saved.packed)
        assertEquals(source.pinnedPacking, saved.pinnedPacking)
        assertEquals(source.packingOrder, saved.packingOrder)
        assertEquals(emptyList<PackingBag>(), TripOps.duplicate(saved, "copy", saved.startDay + 4, "Copy").packingBags)
        assertEquals(emptyList<PackingBag>(), TripOps.returnTrip(saved, "return", saved.startDay + 4, "Return").packingBags)
        assertEquals(emptyList<PackingBag>(), PlanStore.decode("""[{"id":"old","name":"Old","startDay":10}]""").single().packingBags)

        val items = listOf(PackItem.ID_PAPERS, PackItem.BOOKINGS, PackItem.INSURANCE_CARD)
        val checklist = PackingChecklist(items, source.packed, source.packingOrder)
        val filter = packingBagScope(UNASSIGNED_PACKING_BAG, moved, items)
        assertEquals(listOf(PackItem.BOOKINGS, PackItem.INSURANCE_CARD),
            checklist.sections(PackingFilter.ALL, source.pinnedPacking, filter).grouped.getValue(PackCategory.DOCUMENTS))
        assertEquals(PackingCategoryProgress(0, 2), checklist.categoryProgress(PackCategory.DOCUMENTS, filter))
        assertEquals("BOOKINGS\nINSURANCE_CARD", checklist.openItemsText { it.name }) // never bag labels
    }
}
