package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.kiloquest.nav.GuidanceState
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.Polyline
import app.kiloquest.nav.RestStop
import app.kiloquest.nav.Route
import app.kiloquest.nav.StopKind
import app.kiloquest.ui.KiloQuestTheme
import java.time.Instant
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
class PassengerRestStopCardTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() = AppNetwork.configure { false }

    @Test fun buttonIsPassengerOnlyAndDisplaysUnknownSourceAgeAndDetourWithoutRouteActions() {
        val route = Route(Polyline(listOf(LatLon(-40.0, -126.0), LatLon(-39.8, -126.0))), emptyList(), 22_239.0, 900.0)
        val state = mutableStateOf(UiState(route = route, navigating = true, parentScreen = false,
            guidance = GuidanceState(200.0, 0.0, false, 0, 0.0, 20_000.0, false)), referentialEqualityPolicy())
        var requests = 0
        val nav = NavController(rule.activity.application)
        AppNetwork.configure { true }
        rule.setContent {
            KiloQuestTheme(dark = false) {
                PassengerStopsCard(state.value, nav) {
                    assertSame(route, it)
                    requests++
                    PassengerStopResult.Found(
                        RestStop(StopKind.SERVICES, "Fixture", LatLon(-39.95, -126.0), 5500.0, 10.0, false, false),
                        null, Instant.parse("2024-01-02T03:04:05Z"), null,
                    )
                }
            }
        }
        fun text(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
        text(R.string.passenger_stop_search).assertDoesNotExist()
        rule.runOnIdle { state.value = state.value.copy(parentScreen = true) }
        text(R.string.passenger_stop_search).assertIsDisplayed()
        text(R.string.passenger_stop_network_note).assertIsDisplayed()
        assertEquals(0, requests)
        text(R.string.passenger_stop_search).performClick()
        text(R.string.passenger_stop_source_unknown).assertIsDisplayed()
        text(R.string.passenger_stop_detour_unknown).assertIsDisplayed()
        text(R.string.passenger_stop_wc_unknown).assertIsDisplayed()
        text(R.string.passenger_stop_access_unknown).assertIsDisplayed()
        assertEquals(1, requests)
        rule.runOnIdle {
            val equalRoute = route.copy()
            assertEquals(route, equalRoute)
            assertNotSame(route, equalRoute)
            state.value = state.value.copy(route = equalRoute)
        }
        text(R.string.passenger_stop_source_unknown).assertDoesNotExist()
        text(R.string.passenger_stop_search).assertIsDisplayed()
        assertEquals(1, requests)
        rule.runOnIdle { state.value = state.value.copy(parentScreen = false) }
        text(R.string.passenger_stop_source_unknown).assertDoesNotExist()
    }
}

