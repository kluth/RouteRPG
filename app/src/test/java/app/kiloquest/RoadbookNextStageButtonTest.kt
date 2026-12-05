package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.kiloquest.ui.KiloQuestTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h720dp-port")
class RoadbookNextStageButtonTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @OptIn(ExperimentalFoundationApi::class)
    @Test fun buttonScrollsTheHeadingIntoTheExistingRoadbook() {
        val label = rule.activity.getString(R.string.roadbook_jump_to_next_stage)
        rule.setContent {
            val requester = remember { BringIntoViewRequester() }
            KiloQuestTheme {
                Column(Modifier.height(220.dp).verticalScroll(rememberScrollState())) {
                    RoadbookNextStageButton(requester)
                    Spacer(Modifier.height(500.dp))
                    Text("Test stage", Modifier.bringIntoViewRequester(requester))
                    Spacer(Modifier.height(350.dp))
                }
            }
        }

        rule.onNodeWithText("Test stage").assertIsNotDisplayed()
        rule.onNodeWithText(label).performClick()
        rule.onNodeWithText("Test stage").assertIsDisplayed()
    }
}
