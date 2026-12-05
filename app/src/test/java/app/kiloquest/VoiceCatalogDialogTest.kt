package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VoiceCatalogDialogTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun noKeyShowsTheReasonAndPreventsLoading() {
        rule.setContent { VoiceCatalogDialog("", onSelect = { error("unexpected selection") }, onBack = {}) }
        rule.onNodeWithText(rule.activity.getString(R.string.voice_catalog_key_missing)).assertExists()
        rule.onNodeWithText(rule.activity.getString(R.string.voice_catalog_load)).assertIsNotEnabled()
    }
}
