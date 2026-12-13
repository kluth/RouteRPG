package app.kiloquest

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
class PackingRolesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() = AppNetwork.configure { false }
    private val source = PlannedTrip("first", "Fixture", 25_200,
        packed = listOf("ID_PAPERS"), pinnedPacking = listOf("BOOKINGS"),
        packingOrder = listOf("BOOKINGS", "ID_PAPERS"),
        packingToBuy = listOf("INSURANCE_CARD"), packingQuantities = mapOf("BOOKINGS" to PackingQuantity(2, 1)),
        packingBags = listOf(PackingBag("bag", "Bordtasche", listOf("BOOKINGS", "ID_PAPERS"))),
    )
    private val other = PlannedTrip("second", "Another fixture", 25_300,
        packingRoles = mapOf("BOOKINGS" to PackingRole.PASSENGERS.name))

    private fun fixture(): NavController {
        val app = rule.activity.application
        val prefs = app.getSharedPreferences("kq", Context.MODE_PRIVATE)
        prefs.edit().putString("plans", PlanStore.encode(listOf(source, other))).commit()
        return NavController(app).also { it.showPlans(true); it.openPlan(source.id) }
    }

    @Test fun realPlanSelectsAndClearsRoleWhileOtherDimensionsAndTripsSurvive() {
        val nav = fixture()
        AppNetwork.configure { error("Offline role labels must not consult network consent") }
        rule.setContent {
            val state by nav.state.collectAsState()
            KiloQuestTheme { PlansScreen(state, nav) }
        }
        fun label(id: Int) = rule.activity.getString(id)
        fun node(id: Int) = rule.onNodeWithText(label(id))
        fun tapScrolled(id: Int) = node(id).performScrollTo().performClick()
        fun edit() = rule.onNodeWithContentDescription(
            rule.activity.getString(R.string.packing_role_edit_item, label(R.string.pack_bookings))
        ).performScrollTo().performClick()

        node(R.string.packing_role_filter_title).assertDoesNotExist()
        edit()
        rule.onNodeWithContentDescription(label(R.string.packing_role_adults)).performScrollTo().performClick()
        val assigned = source.copy(packingRoles = mapOf("BOOKINGS" to PackingRole.ADULTS.name))
        assertEquals(listOf(assigned, other), nav.state.value.plans)
        assertEquals(listOf(assigned, other), NavController(rule.activity.application).state.value.plans)
        tapScrolled(R.string.packing_role_adults)
        node(R.string.pack_bookings).performScrollTo()
        node(R.string.pack_id_papers).assertDoesNotExist()
        rule.onNodeWithText("Bordtasche").performScrollTo().performClick()
        node(R.string.pack_bookings).performScrollTo()
        rule.onNodeWithText(rule.activity.getString(R.string.packing_quantity_progress, 1, 2)).performScrollTo()
        edit()
        tapScrolled(R.string.packing_role_none)
        assertEquals(listOf(source, other), nav.state.value.plans)
        assertEquals(listOf(source, other), NavController(rule.activity.application).state.value.plans)
        node(R.string.packing_role_filter_title).assertDoesNotExist()
        node(R.string.pack_bookings).performScrollTo()
        node(R.string.pack_id_papers).performScrollTo()
    }

    @Test fun staleRoleWritesAndCopyDoNotLeakOtherTripsOrUnavailableItems() {
        val legacy = PlanStore.decode("""[{"id":"old","name":"Old","startDay":10}]""").single()
        assertTrue(legacy.packingRoles.isEmpty())
        val raw = source.copy(packingRoles = mapOf(
            "BOOKINGS" to PackingRole.TOGETHER.name, "UNKNOWN" to PackingRole.ADULTS.name,
            "TENT_GEAR" to PackingRole.PASSENGERS.name, "ID_PAPERS" to "FREE_TEXT",
        ))
        val restored = PlanStore.decode(PlanStore.encode(listOf(raw))).single()
        assertEquals(mapOf("BOOKINGS" to PackingRole.TOGETHER.name, "TENT_GEAR" to PackingRole.PASSENGERS.name), restored.packingRoles)
        assertEquals(setOf(PackingRole.TOGETHER), packingRolesInList(listOf(PackItem.BOOKINGS), restored.packingRoles))
        assertEquals(emptySet<String>(), packingRoleScope(PackingRole.TOGETHER, listOf(PackItem.BOOKINGS),
            restored.packingRoles, setOf("ID_PAPERS")))
        assertTrue(TripOps.duplicate(restored, "new", restored.startDay, "Copy").packingRoles.isEmpty())
        assertTrue(TripOps.returnTrip(restored, "new", restored.startDay, "Return").packingRoles.isEmpty())

        val nav = fixture()
        assertFalse(nav.setPackingRole(other.id, PackItem.BOOKINGS, PackingRole.PASSENGERS, null))
        assertFalse(nav.setPackingRole(source.id, PackItem.TENT_GEAR, null, PackingRole.PASSENGERS))
        assertTrue(nav.setPackingRole(source.id, PackItem.BOOKINGS, null, PackingRole.ADULTS))
        assertFalse(nav.setPackingRole(source.id, PackItem.BOOKINGS, null, PackingRole.TOGETHER))
        assertTrue(nav.setPackingRole(source.id, PackItem.BOOKINGS, PackingRole.ADULTS, null))
        assertEquals(listOf(source, other), nav.state.value.plans)
    }
}
