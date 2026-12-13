package app.kiloquest

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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
class PackingDailyAmountTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() = AppNetwork.configure { false }
    private val item = PackItem.TRASH_BAGS
    private val partial = PackingQuantity(2, 1)
    private val source = PlannedTrip("first", "Reise A", 25_200,
        packed = listOf("ID_PAPERS"), pinnedPacking = listOf(item.name),
        packingOrder = listOf(item.name), packingToBuy = listOf("INSURANCE_CARD"),
        packingQuantities = mapOf(item.name to partial), packingNotNeeded = listOf("TENT_GEAR"),
        packingBags = listOf(PackingBag("bag", "Bordtasche", listOf(item.name))),
    )
    private val other = PlannedTrip("second", "Reise B", 25_300,
        packingQuantities = mapOf(item.name to PackingQuantity(3, 0)))

    private fun fixture(): NavController {
        val app = rule.activity.application
        val prefs = app.getSharedPreferences("kq", Context.MODE_PRIVATE)
        prefs.edit().putString("plans", PlanStore.encode(listOf(source, other))).commit()
        return NavController(app).also { it.showPlans(true); it.openPlan(source.id) }
    }

    private fun resource(id: Int) = rule.activity.getString(id)
    private fun text(id: Int) = rule.onNodeWithText(resource(id))
    private fun action(id: Int) = rule.onNodeWithContentDescription(
        rule.activity.getString(R.string.packing_quantity_action_item, resource(id), resource(R.string.pack_trash_bags))
    )

    @Test fun realEditorPostsOnlyAfterApplyAndDoesNotAffectOtherTrips() {
        val nav = fixture()
        AppNetwork.configure { error("Offline packing must not consult network consent") }
        rule.setContent {
            val state by nav.state.collectAsState()
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                KiloQuestTheme { PlansScreen(state, nav) }
            }
        }
        action(R.string.packing_quantity_edit).performScrollTo().performClick()
        action(R.string.packing_daily_open).performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        text(R.string.packing_daily_apply).assertDoesNotExist()
        text(R.string.packing_daily_rate).performScrollTo().performTextInput("0,25")
        text(R.string.packing_daily_days).performScrollTo().performTextInput("10")
        text(R.string.packing_daily_preview).performScrollTo().performClick()
        rule.onNodeWithText("0,25 Stück/Tag × 10 Tage = 2,5 Stück. Aufgerundet: 3.").assertExists()
        assertEquals(listOf(source, other), nav.state.value.plans)

        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        text(R.string.packing_daily_apply).assertDoesNotExist()
        assertEquals(listOf(source, other), nav.state.value.plans)
        action(R.string.packing_daily_open).performScrollTo().performClick()
        text(R.string.packing_daily_rate).performScrollTo().performTextInput("0,25")
        text(R.string.packing_daily_days).performScrollTo().performTextInput("10")
        text(R.string.packing_daily_preview).performScrollTo().performClick()
        text(R.string.dlg_cancel).performScrollTo().performClick()
        text(R.string.packing_daily_apply).assertDoesNotExist()
        assertEquals(listOf(source, other), nav.state.value.plans)
        action(R.string.packing_daily_open).performScrollTo().performClick()
        text(R.string.packing_daily_rate).performScrollTo().performTextInput("0,25")
        text(R.string.packing_daily_days).performScrollTo().performTextInput("10")
        text(R.string.packing_daily_preview).performScrollTo().performClick()

        text(R.string.packing_daily_days).performScrollTo().performTextClearance()
        text(R.string.packing_daily_days).performScrollTo().performTextInput("13")
        text(R.string.packing_daily_apply).assertDoesNotExist()
        text(R.string.packing_daily_preview).performScrollTo().performClick()
        rule.onNodeWithText("0,25 Stück/Tag × 13 Tage = 3,25 Stück. Aufgerundet: 4.").assertExists()
        assertEquals(listOf(source, other), NavController(rule.activity.application).state.value.plans)

        // The panel remains open, but even a still-visible old Apply cannot write after a trip edit.
        val changedDate = source.copy(startDay = source.startDay + 4)
        rule.runOnIdle { nav.updatePlan { it.copy(startDay = changedDate.startDay) } }
        text(R.string.packing_daily_apply).performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        text(R.string.packing_daily_stale).assertExists()
        assertEquals(listOf(changedDate, other), nav.state.value.plans)
        text(R.string.packing_daily_preview).performScrollTo().performClick()
        text(R.string.packing_daily_apply).performScrollTo().performClick()

        val applied = changedDate.copy(packingQuantities = mapOf(item.name to PackingQuantity(4, 1)))
        assertEquals(listOf(applied, other), nav.state.value.plans)
        assertEquals(listOf(applied, other), NavController(rule.activity.application).state.value.plans)
        rule.runOnIdle { nav.updatePlan { it.copy(startDay = it.startDay + 1) } }
        assertEquals(listOf(applied.copy(startDay = changedDate.startDay + 1), other), nav.state.value.plans)
        assertTrue(TripOps.duplicate(applied, "new", applied.startDay, "Copy").packingQuantities.isEmpty())
        assertTrue(TripOps.returnTrip(applied, "new", applied.startDay, "Return").packingQuantities.isEmpty())
    }

    @Test fun germanPreviewGrammaticallyDistinguishesOneDayAndManyDays() = checkQuantityWords(
        "1 Stück/Tag × 1 Tag = 1 Stück. Aufgerundet: 1.",
        "2 Stück/Tag × 3 Tage = 6 Stück. Aufgerundet: 6.",
        "0,5 Stück/Tag × 1 Tag = 0,5 Stück. Aufgerundet: 1.",
        "Ziel: 2 → 1 Stück. Bereits gepackt: 1 (unverändert).",
        "Ziel: 2 → 6 Stück. Bereits gepackt: 1 (unverändert).",
    )

    @Test
    @Config(qualifiers = "en-w390dp-h844dp-port-notnight-mdpi")
    fun englishPreviewGrammaticallyDistinguishesOneAndManyPieces() = checkQuantityWords(
        "1 piece/day × 1 day = 1 piece. Rounded up: 1.",
        "2 pieces/day × 3 days = 6 pieces. Rounded up: 6.",
        "0.5 pieces/day × 1 day = 0.5 pieces. Rounded up: 1.",
        "Target: 2 → 1 piece. Already packed: 1 (unchanged).",
        "Target: 2 → 6 pieces. Already packed: 1 (unchanged).",
    )

    private fun checkQuantityWords(one: String, many: String, fractional: String, targetOne: String, targetMany: String) {
        val nav = fixture()
        rule.setContent {
            val state by nav.state.collectAsState()
            KiloQuestTheme { PlansScreen(state, nav) }
        }
        action(R.string.packing_quantity_edit).performScrollTo().performClick()
        action(R.string.packing_daily_open).performScrollTo().performClick()
        fun input(id: Int, value: String) {
            val field = text(id).performScrollTo()
            field.performTextClearance()
            field.performTextInput(value)
        }
        fun check(rate: String, days: String, formula: String, target: String) {
            input(R.string.packing_daily_rate, rate)
            input(R.string.packing_daily_days, days)
            text(R.string.packing_daily_preview).performScrollTo().performClick()
            rule.onNodeWithText(formula).assertExists()
            rule.onNodeWithText(target).assertExists()
            assertEquals(listOf(source, other), nav.state.value.plans)
        }
        check("1", "1", one, targetOne)
        check("2", "3", many, targetMany)
        check("0.5", "1", fractional, targetOne)
    }

    @Test fun obsoleteOrForeignTokenNeverAppliesAndPurchaseOrExclusionAreOutOfScope() {
        val nav = fixture()
        val amount = requireNotNull(PackingDailyAmount.parse("2", "6"))
        fun preview() = requireNotNull(nav.previewPackingDailyAmount(source.id, item, partial, amount))

        val staleDate = preview()
        nav.updatePlan { it.copy(startDay = it.startDay + 1) }
        assertFalse(nav.applyPackingDailyAmount(staleDate))

        val staleTrip = preview()
        nav.openPlan(other.id)
        nav.openPlan(source.id)
        assertFalse(nav.applyPackingDailyAmount(staleTrip))

        val staleRow = preview()
        assertTrue(nav.setPackingNotNeeded(source.id, item, expected = false, notNeeded = true))
        assertNull(nav.previewPackingDailyAmount(source.id, item, partial, amount))
        assertTrue(nav.setPackingNotNeeded(source.id, item, expected = true, notNeeded = false))
        assertFalse(nav.applyPackingDailyAmount(staleRow))

        val discarded = preview()
        val active = preview()
        nav.discardPackingDailyAmount(discarded)
        assertFalse(nav.applyPackingDailyAmount(discarded))
        assertNull(nav.previewPackingDailyAmount(source.id, PackItem.INSURANCE_CARD, PackingQuantity(1, 0), amount))
        assertNull(nav.previewPackingDailyAmount(other.id, item, PackingQuantity(3, 0), amount))
        assertTrue(nav.applyPackingDailyAmount(active))
        assertFalse(nav.applyPackingDailyAmount(active))
        assertEquals(PackingQuantity(12, 1), nav.state.value.plans.first().packingQuantities[item.name])
        assertEquals(other, nav.state.value.plans.last())

        val one = requireNotNull(PackingDailyAmount.parse("0,1", "3"))
        val tooLow = NavController(rule.activity.application).also { it.showPlans(true); it.openPlan(source.id) }
        assertTrue(tooLow.setPackingQuantity(source.id, item, PackingQuantity(12, 1), 12, 2))
        assertNull(tooLow.previewPackingDailyAmount(source.id, item, PackingQuantity(12, 2), one))
        assertEquals(PackingQuantity(12, 2), tooLow.state.value.plans.first().packingQuantities[item.name])
    }

    @Test fun multiplicationIsExactBoundedAndOnlyPositiveManualValuesAreAccepted() {
        fun target(rate: String, days: String) = PackingDailyAmount.parse(rate, days)?.target
        assertEquals(12, target("2", "6"))
        assertEquals(2, target("0,25", "6"))
        assertEquals(2, target("0.25", "8"))
        assertEquals(1, target("0.001", "1"))
        assertEquals(99, target("33", "3"))
        for ((rate, days) in listOf(
            "" to "", "0" to "2", "-1" to "5", "1E2" to "1", "1,000.5" to "2",
            "0,0001" to "1", "50" to "2", "99,001" to "1", "1" to "100",
            "1" to "0", "1" to "2,5", "9".repeat(10000) to "6",
        )) assertNull(target(rate, days))
    }
}
