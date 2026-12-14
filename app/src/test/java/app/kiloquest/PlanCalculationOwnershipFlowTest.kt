package app.kiloquest

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.FileProvider
import app.kiloquest.nav.ItineraryPlanner
import app.kiloquest.nav.LegSummary
import app.kiloquest.nav.PlanPlace
import app.kiloquest.nav.PlanStore
import app.kiloquest.nav.PlannedTrip
import app.kiloquest.nav.Polyline
import app.kiloquest.nav.Route
import app.kiloquest.ui.KiloQuestTheme
import java.io.File
import kotlinx.coroutines.CompletableDeferred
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
class PlanCalculationOwnershipFlowTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() = AppNetwork.configure { false }

    private val app get() = rule.activity.application
    private val a = PlannedTrip("synthetic-a", "Beispiel A", 25_200,
        PlanPlace("Start A", 49.0, 6.0), PlanPlace("Ziel A", 50.0, 6.0))
    private val b = PlannedTrip("synthetic-b", "Beispiel B", 25_300,
        PlanPlace("Start B", 51.0, 6.0), PlanPlace("Ziel B", 52.0, 6.0))
    private data class Pending(val plan: PlannedTrip, val hours: Int, val completion: CompletableDeferred<PlanResult>)
    private val requested = mutableListOf<Pending>()

    private fun fixture(): NavController {
        // Each Robolectric method has a fresh cache directory. Reattach the manifest
        // provider so AndroidX cannot reuse the previous method's authority path.
        val authority = app.packageName + ".files"
        val providerInfo = requireNotNull(app.packageManager.resolveContentProvider(authority, PackageManager.GET_META_DATA))
        FileProvider().attachInfo(app, providerInfo)
        val prefs = app.getSharedPreferences("kq", Context.MODE_PRIVATE)
        prefs.edit().remove("trip").putString("plans", PlanStore.encode(listOf(a, b))).commit()
        val nav = NavController(app) { plan, hours ->
            val completion = CompletableDeferred<PlanResult>()
            requested += Pending(plan, hours, completion)
            completion.await()
        }
        nav.showPlans(true)
        nav.openPlan(a.id)
        AppNetwork.configure { error("Offline controlled computation must not consult network consent") }
        rule.setContent {
            val state by nav.state.collectAsState()
            KiloQuestTheme { PlansScreen(state, nav) }
        }
        return nav
    }

    private fun n(id: Int, vararg args: Any) = rule.onNodeWithText(rule.activity.getString(id, *args))
    private fun click(id: Int) = n(id).performScrollTo().performClick()

    private fun answer(index: Int, duration: Double, distance: Double) {
        rule.runOnIdle {
            val request = requested[index]
            val plan = request.plan
            val start = plan.origin!!
            val end = plan.destination!!
            val route = Route(Polyline(listOf(start.position, end.position)), emptyList(), distance, duration)
            val itinerary = ItineraryPlanner.build(plan.startDay, start.name, end.name, emptyList(),
                listOf(LegSummary(distance, duration)), request.hours * 3600.0)
            val nights = itinerary.legs.single().roadNights.map { PlanNight(0, it, start.position, "Synthetische Nacht") }
            assertTrue(request.completion.complete(PlanResult(itinerary = itinerary, legRoutes = listOf(route), nights = nights)))
        }
        rule.waitForIdle()
    }

    @Test fun delayedRealCalculationCannotFeedOtherPlanUsePackageOrExport() {
        val nav = fixture()
        click(R.string.plan_calculate)
        assertEquals(a, requested.single().plan)
        rule.runOnIdle { nav.openPlan(b.id) }
        answer(0, 15 * 3600.0, 150_000.0)
        assertNull(nav.state.value.planResult)
        n(R.string.plan_use_as_trip).assertDoesNotExist()
        n(R.string.plan_save_offline, 0).assertDoesNotExist()
        rule.runOnIdle {
            nav.usePlanAsTrip()
            nav.downloadPlanPackages()
            assertNull(nav.state.value.trip)
            assertEquals(PackagePhase.IDLE, nav.state.value.pkg.phase)
        }
        click(R.string.plan_export)
        val calendar = File(app.cacheDir, "shared/trip.ics").readText()
        assertTrue(calendar.contains("UID:synthetic-b-start@kiloquest.local"))
        assertFalse(calendar.contains("UID:synthetic-b-arrival@kiloquest.local"))
        assertFalse(calendar.contains("synthetic-a"))
    }

    @Test fun afterAbaAnOldCompletionCannotReplaceTheNewerSuccessfulRequest() {
        val nav = fixture()
        click(R.string.plan_calculate)
        rule.runOnIdle { nav.openPlan(b.id); nav.openPlan(a.id) }
        click(R.string.plan_calculate)
        assertEquals(listOf(a, a), requested.map { it.plan })
        answer(1, 1800.0, 25_000.0)
        val ready = ownedPlanResult(nav.state.value)
        assertNotNull(ready)
        assertEquals(25_000.0, ready!!.legRoutes.single().lengthMeters, 0.0)
        n(R.string.plan_use_as_trip).assertExists()
        answer(0, 15 * 3600.0, 150_000.0)
        assertSame(ready, nav.state.value.planResult)
        assertSame(ready, ownedPlanResult(nav.state.value))
        click(R.string.plan_export)
        val calendar = File(app.cacheDir, "shared/trip.ics").readText()
        assertTrue(calendar.contains("UID:synthetic-a-arrival@kiloquest.local"))
    }

    @Test fun competingLaunchWithSameInputsAlsoUsesOnlyTheNewestCompletion() {
        val nav = fixture()
        click(R.string.plan_calculate)
        rule.runOnIdle { nav.calculatePlan() }
        assertEquals(listOf(a, a), requested.map { it.plan })
        answer(0, 1800.0, 25_000.0)
        assertTrue(nav.state.value.planResult!!.loading)
        assertTrue(ownedPlanResult(nav.state.value)!!.loading)
        answer(1, 1800.0, 30_000.0)
        assertEquals(30_000.0, ownedPlanResult(nav.state.value)!!.legRoutes.single().lengthMeters, 0.0)
    }
}
