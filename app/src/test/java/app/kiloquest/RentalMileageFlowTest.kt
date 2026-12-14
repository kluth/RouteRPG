package app.kiloquest

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kiloquest.nav.ItineraryPlanner
import app.kiloquest.nav.LegSummary
import app.kiloquest.nav.PlanPlace
import app.kiloquest.nav.PlanStore
import app.kiloquest.nav.PlannedTrip
import app.kiloquest.nav.Polyline
import app.kiloquest.nav.Route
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
@Config(sdk = [34], application = Application::class, qualifiers = "de-rDE-w320dp-h800dp-port-notnight-mdpi")
class RentalMileageFlowTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() = AppNetwork.configure { false }

    private val baseline = PlannedTrip(
        "rental-fixture", "Testreise", 25_200,
        PlanPlace("Start", 49.0, 6.0), PlanPlace("Ziel", 50.0, 6.0),
    )
    private val generation = Any()
    private val shown = mutableStateOf(baseline)
    private val available = mutableStateOf(result(180_000.0, 3_600.0))
    private val moving = mutableStateOf(false)

    private fun result(distance: Double, duration: Double): PlanResult {
        val origin = baseline.origin!!
        val target = baseline.destination!!
        val route = Route(Polyline(listOf(origin.position, target.position)), emptyList(), distance, duration)
        return PlanResult(
            itinerary = ItineraryPlanner.build(baseline.startDay, origin.name, target.name, emptyList(),
                listOf(LegSummary(distance, duration)), 8 * 3_600.0),
            legRoutes = listOf(route), mileageSource = rentalMileageSource(baseline, 8), mileageGeneration = generation,
        )
    }

    private fun fixture(): NavController {
        val app = rule.activity.application
        app.getSharedPreferences("kq", Context.MODE_PRIVATE).edit()
            .putString("plans", PlanStore.encode(listOf(baseline))).commit()
        val nav = NavController(app).also { it.showPlans(true); it.openPlan(baseline.id) }
        AppNetwork.configure { error("Offline mileage comparison must not consult consent") }
        rule.setContent {
            val current = nav.state.collectAsState().value
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                KiloQuestTheme {
                    PlansScreen(current.copy(plans = listOf(shown.value), planResult = available.value,
                        speedKmh = if (moving.value) 20 else 0, rentalMileageGeneration = generation), nav)
                }
            }
        }
        return nav
    }

    private fun n(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
    private fun click(id: Int) = n(id).performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
    private fun limit(value: String) {
        val input = n(R.string.rental_mileage_limit).performScrollTo()
        input.performTextClearance()
        input.performTextInput(value)
    }

    @Test fun germanTwoTimesRequiresUnitAndNeverUsesAResultFromTheOldPlan() {
        val nav = fixture()
        click(R.string.rental_mileage_open)
        click(R.string.rental_mileage_total)
        limit("120")
        n(R.string.rental_mileage_need_rule).assertExists()
        click(R.string.rental_mileage_km)
        n(R.string.rental_mileage_over).assertExists()
        click(R.string.rental_mileage_miles)
        n(R.string.rental_mileage_within).assertExists()
        rule.runOnIdle { shown.value = baseline.copy(destination = baseline.destination!!.copy(lat = 52.0)) }
        n(R.string.rental_mileage_unknown_route).assertExists()
        n(R.string.rental_mileage_within).assertDoesNotExist()
        assertEquals(listOf(baseline), nav.state.value.plans)
        assertNull(nav.state.value.route)
    }

    @Test @Config(qualifiers = "en-rUS-w320dp-h800dp-port-notnight-mdpi")
    fun englishTwoTimesDoesNotDivideMultiDayDistanceAndHidesWhileMoving() {
        fixture()
        click(R.string.rental_mileage_open)
        click(R.string.rental_mileage_day)
        click(R.string.rental_mileage_km)
        limit("200")
        n(R.string.rental_mileage_within).assertExists()
        rule.runOnIdle { available.value = result(180_000.0, 10 * 3_600.0) }
        n(R.string.rental_mileage_unknown_days).assertExists()
        n(R.string.rental_mileage_within).assertDoesNotExist()
        rule.runOnIdle { moving.value = true }
        n(R.string.rental_mileage_open).assertDoesNotExist()
    }

    @Test fun completenessAndExactContractBoundary() {
        val current = result(100_000.0, 900.0)
        fun check(plan: PlannedTrip, proof: PlanResult, hours: Int = 8, limit: String = "100") =
            compareRentalMileage(plan, proof, hours, RentalMileageScope.TOTAL, RentalMileageUnit.KM, limit, generation)
        assertEquals(RentalMileageCheck.Compared(100.0, 100.0, false), check(baseline, current))
        assertEquals(RentalMileageCheck.NeedRule, check(baseline, current, limit = "1,000"))
        assertEquals(RentalMileageCheck.UnknownRoute, check(baseline, current.copy(legRoutes = emptyList())))
        assertEquals(RentalMileageCheck.UnknownRoute, check(baseline, current.copy(mileageSource = null)))
        assertEquals(RentalMileageCheck.UnknownRoute, check(baseline, current.copy(mileageGeneration = Any())))
        assertEquals(RentalMileageCheck.UnknownRoute, check(baseline.copy(id = "different"), current))
        assertEquals(RentalMileageCheck.UnknownRoute, check(baseline, current, hours = 7))
    }
}
