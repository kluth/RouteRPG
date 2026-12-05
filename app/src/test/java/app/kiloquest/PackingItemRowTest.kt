package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kiloquest.nav.PackCategory
import app.kiloquest.ui.KiloQuestTheme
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
class PackingItemRowTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun filterOptionsStayReachableAndMutuallyExclusiveAtLargeType() {
        val ids = listOf(
            R.string.pack_checklist_filter_all,
            R.string.pack_checklist_unpacked_only,
            R.string.pack_checklist_packed_only,
        )
        val options = ids.map { rule.activity.getString(it) }
        rule.setContent {
            val density = LocalDensity.current.density
            var selected by remember { mutableStateOf(PackingFilter.ALL) }
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 1.8f)) {
                KiloQuestTheme {
                    Column(Modifier.width(256.dp)) {
                        PackingFilterChips(selected = selected, onSelect = { selected = it })
                    }
                }
            }
        }

        options.forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        options.indices.forEach { selected ->
            rule.onNodeWithText(options[selected]).performClick().assertIsSelected()
            options.indices.filter { it != selected }.forEach {
                rule.onNodeWithText(options[it]).assertIsNotSelected()
            }
        }
    }

    @Test fun labelRowTapsAndAccessibleClicksUseTheSameSingleToggle() {
        val role = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)
        val label = "Water bottles"
        val open = rule.activity.getString(R.string.pack_checklist_open)
        val packed = rule.activity.getString(R.string.pack_checklist_packed)
        var toggleCalls = 0

        rule.setContent {
            var checked by remember { mutableStateOf(false) }
            KiloQuestTheme {
                PackingItemRow(label = label, packed = checked, onToggle = {
                    toggleCalls++
                    checked = !checked
                })
            }
        }

        rule.onAllNodes(role, useUnmergedTree = true).assertCountEquals(1)
        val row = rule.onNodeWithText(label)
        row.assert(role).assertIsOff()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, open))

        // Tap on the empty right side of the row, deliberately far from the checkbox.
        row.performTouchInput { click(Offset(width * 0.9f, center.y)) }
        row.assertIsOn().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, packed))

        row.performClick()
        row.assertIsOff()
        rule.runOnIdle { assertEquals(2, toggleCalls) }
    }

    @Test fun undoShowsTheAffectedItemAndInvokesOneCallback() {
        val item = "Travel documents"
        val undo = rule.activity.getString(R.string.pack_checklist_undo, item)
        var calls = 0

        rule.setContent {
            KiloQuestTheme { PackingUndoButton(item) { calls++ } }
        }

        rule.onAllNodes(hasClickAction(), useUnmergedTree = true).assertCountEquals(1)
        rule.onNodeWithText(undo).performClick()
        rule.runOnIdle { assertEquals(1, calls) }
    }

    @Test fun categoryProgressIsAnnouncedAsOneHeading() {
        val category = rule.activity.getString(R.string.packcat_documents)
        val heading = rule.activity.getString(R.string.pack_checklist_category_progress, category, 1, 3)

        rule.setContent {
            KiloQuestTheme { PackingCategoryHeader(PackCategory.DOCUMENTS, PackingCategoryProgress(1, 3)) }
        }

        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading), useUnmergedTree = true)
            .assertCountEquals(1)
        rule.onNodeWithText(heading)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }

    @Test fun campingLabelAndAccessibleClickUseOneNamedSwitch() {
        val role = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
        val label = rule.activity.getString(R.string.plan_camping)
        val changes = mutableListOf<Boolean>()
        rule.setContent {
            var checked by remember { mutableStateOf(false) }
            KiloQuestTheme {
                CampingOptionRow(checked = checked, onCheckedChange = { value ->
                    changes += value
                    checked = value
                })
            }
        }
        rule.onAllNodes(role, useUnmergedTree = true).assertCountEquals(1)
        rule.onAllNodes(hasClickAction(), useUnmergedTree = true).assertCountEquals(1)
        val row = rule.onNodeWithText(label)
        row.assert(role).assertIsOff()
        rule.onNodeWithText(label, useUnmergedTree = true).performTouchInput { click() }
        row.assertIsOn()
        row.performClick()
        row.assertIsOff()
        rule.runOnIdle { assertEquals(listOf(true, false), changes) }
    }
}
