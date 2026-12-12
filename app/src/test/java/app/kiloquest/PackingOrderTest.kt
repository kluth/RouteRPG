package app.kiloquest

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import app.kiloquest.nav.PackCategory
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
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-port-notnight-xxhdpi")
class PackingOrderTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val source = PlannedTrip("first", "Fixture one", 25_200,
        packed = listOf("ID_PAPERS"), pinnedPacking = listOf("INSURANCE_CARD"))
    private val other = PlannedTrip("second", "Fixture two", 25_300, packed = listOf("MEDICINE"))

    private fun fixture(): NavController {
        val app = rule.activity.application
        val prefs = app.getSharedPreferences("kq", Context.MODE_PRIVATE)
        prefs.edit().putString("plans", PlanStore.encode(listOf(source, other))).commit()
        return NavController(app).also { it.openPlan(source.id) }
    }

    @Test fun reorderFromOpenFilterKeepsPackedPinsAndActualSavedOrderAtDoubleFont() {
        val nav = fixture()
        rule.setContent {
            val state by nav.state.collectAsState()
            val plan = state.plans.first { it.id == source.id }
            val ratio = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(ratio, 2f)) {
                KiloQuestTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        PackingSection(nav, plan, planPackingChecklist(state, plan))
                    }
                }
            }
        }
        fun tap(id: Int) = rule.onNodeWithText(rule.activity.getString(id)).let { node ->
            if (id == R.string.pack_order_cancel || id == R.string.pack_order_save) node.performClick()
            else node.performScrollTo().performClick()
        }
        fun up(id: Int) = rule.onNodeWithContentDescription(
            rule.activity.getString(R.string.pack_order_up, rule.activity.getString(id)),
        )
        tap(R.string.pack_checklist_unpacked_only)
        rule.onNodeWithText(rule.activity.getString(R.string.pack_id_papers)).assertDoesNotExist()
        tap(R.string.pack_order_action)
        up(R.string.pack_id_papers).assertIsNotEnabled()
        up(R.string.pack_bookings).performScrollTo().assertIsEnabled().performClick().assertIsNotEnabled()
        tap(R.string.pack_order_cancel)
        assertEquals(listOf(source, other), nav.state.value.plans)

        tap(R.string.pack_order_action)
        up(R.string.pack_bookings).performScrollTo().assertIsEnabled().performClick()
        tap(R.string.pack_order_save)
        val saved = nav.state.value.plans.first()
        assertEquals(listOf("BOOKINGS", "ID_PAPERS"), saved.packingOrder.take(2))
        assertEquals(source.pinnedPacking, saved.pinnedPacking)
        assertEquals(source.packed, saved.packed)
        assertEquals(other, nav.state.value.plans.last())
        val restarted = NavController(rule.activity.application).state.value
        assertEquals(listOf(saved, other), restarted.plans)
        assertEquals(listOf(PackItem.BOOKINGS, PackItem.ID_PAPERS, PackItem.CASH_CARDS),
            planPackingChecklist(restarted, saved).sections(PackingFilter.ALL, saved.pinnedPacking)
                .grouped.getValue(PackCategory.DOCUMENTS))
        tap(R.string.pack_checklist_filter_all)
        rule.onNodeWithText(rule.activity.getString(R.string.pack_id_papers)).assertIsOn()
        tap(R.string.pack_checklist_unpacked_only)
        rule.onNodeWithText(rule.activity.getString(R.string.pack_id_papers)).assertDoesNotExist()
        tap(R.string.pack_checklist_filter_all)
        tap(R.string.pack_order_action)
        up(R.string.pack_bookings).assertIsNotEnabled()
    }

    @Test fun seasonalRowsKeepStoredSlotsNewRowsAppendAndStableIdsIgnoreDisplayText() {
        val saved = listOf("SPARE_CLOTHES", "WINTER_GEAR", "RAIN_JACKET", "BOGUS", "CHARGERS")
        val offSeason = listOf(PackItem.CHARGERS, PackItem.RAIN_JACKET, PackItem.SPARE_CLOTHES, PackItem.SUN_PROTECTION)
        val seed = packingOrderIds(offSeason, saved)
        assertEquals(listOf("SPARE_CLOTHES", "WINTER_GEAR", "RAIN_JACKET", "SUN_PROTECTION", "CHARGERS"), seed)
        val arranged = checkNotNull(movePackingOrder(seed, offSeason, PackItem.RAIN_JACKET, -1))
        assertEquals(listOf("RAIN_JACKET", "WINTER_GEAR", "SPARE_CLOTHES", "SUN_PROTECTION", "CHARGERS"), arranged)
        assertNull(movePackingOrder(arranged, offSeason, PackItem.CHARGERS, -1))
        assertNull(movePackingOrder(arranged, offSeason, PackItem.WINTER_GEAR, 1))
        assertNull(movePackingOrder(arranged, offSeason, PackItem.RAIN_JACKET, 0))
        val tally = PackingChecklist(offSeason + PackItem.WINTER_GEAR, listOf("WINTER_GEAR"), arranged)
        assertEquals(listOf(PackItem.RAIN_JACKET, PackItem.WINTER_GEAR, PackItem.SPARE_CLOTHES, PackItem.SUN_PROTECTION),
            tally.sections(PackingFilter.ALL, emptyList()).grouped.getValue(PackCategory.CLOTHES))
        assertEquals(listOf(PackItem.RAIN_JACKET, PackItem.SPARE_CLOTHES, PackItem.SUN_PROTECTION),
            tally.sections(PackingFilter.OPEN, emptyList()).grouped.getValue(PackCategory.CLOTHES))
    }

    @Test fun saveRejectsStaleWrongTripOrInvalidIdsAndDoesNotCopyOrder() {
        val nav = fixture()
        val available = planPackingChecklist(nav.state.value, source).visibleItems(PackingFilter.ALL)
        val seed = packingOrderIds(available, emptyList())
        val next = checkNotNull(movePackingOrder(seed, available, PackItem.BOOKINGS, -1))
        val keys = seed.toSet()
        assertFalse(nav.savePackingOrder(other.id, emptyList(), keys, next))
        assertFalse(nav.savePackingOrder(source.id, emptyList(), keys - "BOOKINGS", next))
        assertFalse(nav.savePackingOrder(source.id, emptyList(), keys, next + next.first()))
        assertFalse(nav.savePackingOrder(source.id, emptyList(), keys, next.reversed()))
        assertTrue(nav.savePackingOrder(source.id, emptyList(), keys, next))
        assertFalse(nav.savePackingOrder(source.id, emptyList(), keys, seed))
        val edited = nav.state.value.plans.first()
        assertEquals(emptyList<String>(), TripOps.returnTrip(edited, "return", 25_300, "Return").packingOrder)
        assertEquals(emptyList<String>(), TripOps.duplicate(edited, "copy", 25_300, "copy").packingOrder)
        assertEquals(emptyList<String>(), PlanStore.decode("""[{"id":"old","name":"Old","startDay":10}]""").single().packingOrder)
    }
}
