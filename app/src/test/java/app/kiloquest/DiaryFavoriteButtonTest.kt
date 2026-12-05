package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import app.kiloquest.ui.KiloQuestTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class DiaryFavoriteButtonTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun favoriteHasAnEntryLabelAndOneReversibleCheckedState() {
        val title = "Synthetic diary entry"
        val label = rule.activity.getString(R.string.diary_favorite_entry, title)
        rule.setContent {
            var favorite by remember { mutableStateOf(false) }
            KiloQuestTheme { DiaryFavoriteButton(title, favorite, onFavoriteChange = { favorite = it }) }
        }
        val toggle = rule.onNodeWithContentDescription(label)
        toggle.assertIsOff().performClick()
        toggle.assertIsOn().performClick()
        toggle.assertIsOff()
    }
}
