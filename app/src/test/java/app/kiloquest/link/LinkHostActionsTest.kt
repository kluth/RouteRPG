package app.kiloquest.link

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import app.kiloquest.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class LinkHostActionsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun existingConnectionsDoNotHidePairingOrTurnItIntoStop() {
        var requests = 0
        var stops = 0
        compose.setContent {
            MaterialTheme { Column { LinkHostActions(true, { requests++ }, { stops++ }) } }
        }
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        compose.onNodeWithText(ctx.getString(R.string.link_stop)).assertIsDisplayed()
        compose.onNodeWithText(ctx.getString(R.string.link_start)).assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, requests)
            assertEquals(0, stops)
        }
    }

    @Test fun inactiveHostCanStartButCannotShowStop() {
        compose.setContent { MaterialTheme { Column { LinkHostActions(false, {}, {}) } } }
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        compose.onNodeWithText(ctx.getString(R.string.link_start)).assertIsDisplayed()
        compose.onNodeWithText(ctx.getString(R.string.link_stop)).assertDoesNotExist()
    }
}
