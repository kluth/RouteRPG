package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kiloquest.nav.PlannedTrip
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
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h720dp-port")
class NextPlannedTripCardTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun show(plan: PlannedTrip, onOpen: () -> Unit = {}) {
        rule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 1.8f)) {
                KiloQuestTheme {
                    Column(Modifier.width(256.dp)) {
                        NextPlannedTripCard(plan, 100, onOpen)
                    }
                }
            }
        }
    }

    @Test fun todayStatusAndHeadingRemainVisibleAndButtonOpensExactlyOnceAtLargeType() {
        var opens = 0
        val title = "Trip to the coast and the mountains"
        show(PlannedTrip("one", title, 100)) { opens++ }
        rule.onNodeWithText(rule.activity.getString(R.string.plans_leaving_today)).assertIsDisplayed()
        rule.onNodeWithText(title)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
            .assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.plans_open_next)).assertIsDisplayed().performClick()
        rule.runOnIdle { assertEquals(1, opens) }
    }

    @Test fun upcomingStatusUsesTheExistingPluralWithoutMovingTheActionOffScreen() {
        show(PlannedTrip("two", "Weekend trip", 103))
        val days = rule.activity.resources.getQuantityString(R.plurals.plan_in_days, 3, 3)
        rule.onNodeWithText(rule.activity.getString(R.string.plans_next_status, days)).assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.plans_open_next)).assertIsDisplayed()
    }
}
