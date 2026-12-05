package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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
class DiaryPhotoCardTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun narrowCardHasOneHeadingAndOneConfirmationActionAtLargeType() {
        verifyCard(withPhoto = true)
    }

    @Test fun unavailablePhotosDoNotRemoveTheEntryOrItsConfirmationAction() {
        verifyCard(withPhoto = false)
    }

    private fun verifyCard(withPhoto: Boolean) {
        var confirmationRequests = 0
        val title = rule.activity.getString(R.string.diary_line_photo)
        val deleteText = rule.activity.getString(R.string.diary_delete_one)
        rule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 1.8f)) {
                KiloQuestTheme {
                    val photos = remember(withPhoto) { if (withPhoto) listOf(ImageBitmap(12, 8)) else emptyList() }
                    Surface(Modifier.width(256.dp)) {
                        DiaryPhotoCard(title, photos) { confirmationRequests++ }
                    }
                }
            }
        }

        rule.onAllNodes(hasClickAction(), useUnmergedTree = true).assertCountEquals(1)
        rule.onNodeWithText(title)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
            .assertIsDisplayed()
        rule.onNodeWithText(deleteText).assertIsDisplayed().performClick()
        rule.runOnIdle { assertEquals(1, confirmationRequests) }
    }
}
