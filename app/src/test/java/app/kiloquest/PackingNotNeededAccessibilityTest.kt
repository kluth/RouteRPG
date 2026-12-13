package app.kiloquest

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kiloquest.nav.PlanStore
import app.kiloquest.nav.PlannedTrip
import app.kiloquest.ui.KiloQuestTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class PackingNotNeededAccessibilityTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() = AppNetwork.configure { false }

    @Test
    @Config(qualifiers = "de-rDE-w320dp-h480dp-port-notnight-mdpi")
    fun excludedItemsStayNamedAndRestoringIsASeparateActionInNarrowPortrait() =
        verifyExcludedRows()

    @Test
    @Config(qualifiers = "en-rUS-w480dp-h300dp-land-notnight-mdpi")
    fun excludedItemsStayNamedAndRestoringIsASeparateActionInShortLandscape() =
        verifyExcludedRows()

    private fun verifyExcludedRows() {
        val plan = PlannedTrip(
            "test-plan", "Fixture", 25_200,
            packed = listOf("ID_PAPERS"), packingNotNeeded = listOf("ID_PAPERS", "TENT_GEAR"),
        )
        val app = rule.activity.application
        val prefs = app.getSharedPreferences("kq", Context.MODE_PRIVATE)
        prefs.edit().putString("plans", PlanStore.encode(listOf(plan))).commit()
        val nav = NavController(app).also { it.showPlans(true); it.openPlan(plan.id) }
        AppNetwork.configure { error("Offline packing must not consult network consent") }
        rule.setContent {
            val state by nav.state.collectAsState()
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                KiloQuestTheme { PlansScreen(state, nav) }
            }
        }

        node(R.string.packing_not_needed_filter).performScrollTo().performClick()
        node(R.string.packing_not_needed_section).performScrollTo()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        val excluded = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, label(R.string.packing_not_needed_section))
        node(R.string.pack_id_papers).performScrollTo().assertIsDisplayed()
            .assert(excluded).assertTextEquals(label(R.string.pack_id_papers)).assertHasNoClickAction()
        node(R.string.pack_tent_gear).performScrollTo().assertIsDisplayed()
            .assert(excluded)
            .assertTextEquals(label(R.string.pack_tent_gear), label(R.string.packing_not_needed_not_suggested))
            .assertHasNoClickAction()
        rule.runOnIdle { assertEquals(listOf(plan), nav.state.value.plans) }
        val restore = rule.activity.getString(
            R.string.packing_not_needed_action_item,
            label(R.string.packing_not_needed_restore), label(R.string.pack_tent_gear),
        )
        rule.onNodeWithContentDescription(restore).performScrollTo().assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp).assertHasClickAction().performClick()
        node(R.string.pack_tent_gear).assertDoesNotExist()
        rule.runOnIdle {
            assertEquals(listOf(plan.copy(packingNotNeeded = listOf("ID_PAPERS"))), nav.state.value.plans)
        }
    }

    private fun label(id: Int) = rule.activity.getString(id)
    private fun node(id: Int) = rule.onNodeWithText(label(id))
}
