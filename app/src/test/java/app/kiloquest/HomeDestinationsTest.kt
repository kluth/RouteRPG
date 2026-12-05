package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import app.kiloquest.ui.KiloQuestTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w320dp-h720dp-port")
class HomeDestinationsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private fun text(id: Int) = rule.activity.getString(id)

    @Test fun destinationsAreVisibleAndIndependentAtDoubleFontScale() {
        val tapped = mutableListOf<String>()
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                KiloQuestTheme {
                    HomeDestinations({ tapped += "trips" }, { tapped += "passenger" }, { tapped += "diary" })
                }
            }
        }
        rule.onNodeWithText(text(R.string.home_map)).assertIsDisplayed()
        for (res in listOf(R.string.home_trips, R.string.home_passenger, R.string.home_diary)) {
            rule.onNodeWithText(text(res)).assertIsDisplayed().performClick()
        }
        rule.runOnIdle { assertEquals(listOf("trips", "passenger", "diary"), tapped) }
    }

    @Test fun parkedTripHubBackReturnsToPlansThenMap() {
        val vm = NavController(ApplicationProvider.getApplicationContext<Application>())
        rule.setContent {
            val state by vm.state.collectAsState()
            KiloQuestTheme { Box(Modifier.fillMaxSize()) { AppOverlays(state, vm) } }
        }
        rule.onNodeWithText(text(R.string.home_trips)).performClick()
        rule.onNodeWithText(text(R.string.home_active_trip)).performClick()
        rule.runOnIdle { assertTrue(vm.state.value.tripScreen); assertTrue(vm.state.value.plansScreen) }
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.runOnIdle { assertFalse(vm.state.value.tripScreen); assertTrue(vm.state.value.plansScreen) }
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.onNodeWithText(text(R.string.home_map)).assertIsDisplayed()
    }

    @Test fun navigationDoesNotExposeParkedDestinations() {
        val vm = NavController(ApplicationProvider.getApplicationContext<Application>())
        rule.setContent {
            KiloQuestTheme { Box(Modifier.fillMaxSize()) { AppOverlays(UiState(navigating = true), vm) } }
        }
        for (res in listOf(R.string.home_map, R.string.home_trips, R.string.home_passenger, R.string.home_diary)) {
            rule.onNodeWithText(text(res)).assertDoesNotExist()
        }
    }
}
