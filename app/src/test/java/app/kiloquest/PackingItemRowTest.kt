package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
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
}
