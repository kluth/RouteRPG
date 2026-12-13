package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kiloquest.nav.GuidanceState
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.Polyline
import app.kiloquest.nav.RestStop
import app.kiloquest.nav.Route
import app.kiloquest.nav.StopKind
import app.kiloquest.ui.KiloQuestTheme
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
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
@Config(sdk = [34], application = Application::class)
class PassengerStopAccessibilityTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() = AppNetwork.configure { false }

    @Test
    @Config(qualifiers = "de-rDE-w320dp-h480dp-port-notnight-mdpi")
    fun germanNarrowFoundKeepsUnknownDetailsAndReadableProvenance() {
        val fetched = Instant.parse("2024-01-02T03:04:05Z")
        val response = PassengerStopResult.Found(
            RestStop(StopKind.SERVICES, "Raststation am Fluss", LatLon(-39.95, -126.0),
                5500.0, 10.0, false, false),
            null, fetched, null,
        )
        with(installCard()) {
            submit(response)
            val result = rule.onNodeWithText("Raststation am Fluss", substring = true)
            result.performScrollTo().assertIsDisplayed().assert(polite)
            val detour = node(R.string.passenger_stop_detour_unknown)
            val wc = node(R.string.passenger_stop_wc_unknown)
            val access = node(R.string.passenger_stop_access_unknown)
            val source = node(R.string.passenger_stop_source_unknown)
            assertTrue(result.fetchSemanticsNode().positionInRoot.y < detour.fetchSemanticsNode().positionInRoot.y)
            assertTrue(detour.fetchSemanticsNode().positionInRoot.y < wc.fetchSemanticsNode().positionInRoot.y)
            assertTrue(wc.fetchSemanticsNode().positionInRoot.y < access.fetchSemanticsNode().positionInRoot.y)
            assertTrue(access.fetchSemanticsNode().positionInRoot.y < source.fetchSemanticsNode().positionInRoot.y)
            listOf(detour, wc, access, source).forEach { it.performScrollTo().assertIsDisplayed() }
            assertTrue(source.fetchSemanticsNode().size.height > 60)
            rule.onNodeWithText("Abgefragt am", substring = true).performScrollTo().assertIsDisplayed()
            assertProvenance(rule.activity.getString(R.string.passenger_stop_source_unknown), "Abgefragt am")
            assertEquals(1, requests)
        }
    }

    @Test
    @Config(qualifiers = "en-rUS-w480dp-h300dp-land-notnight-mdpi")
    fun englishShortLandscapeKeepsMapAgeDistinctFromQueryTimeInOneReadingStop() {
        val response = PassengerStopResult.Found(
            RestStop(StopKind.REST_AREA, "Synthetic River Rest", LatLon(-39.95, -126.0),
                5500.0, 10.0, playgroundNearby = false, toiletsNearby = true),
            Instant.parse("2024-01-01T01:02:00Z"),
            Instant.parse("2024-01-03T03:04:00Z"),
            700.0,
        )
        with(installCard()) {
            submit(response)
            rule.onNodeWithText("Synthetic River Rest", substring = true).performScrollTo().assert(polite)
            node(R.string.passenger_stop_wc_nearby).performScrollTo().assertIsDisplayed()
            assertProvenance("not live", "Looked up at")
            assertEquals(1, requests)
        }
    }

    private fun assertProvenance(source: String, fetchedPrefix: String) {
        rule.onNode(hasText(source, substring = true) and hasText(fetchedPrefix, substring = true))
            .performScrollTo().assertIsDisplayed().assertHasNoClickAction().assert(!polite)
    }

    @Test
    @Config(qualifiers = "en-rUS-w360dp-h480dp-port-notnight-mdpi")
    fun englishNarrowCountsEmptyAndUnavailableAsDifferentPoliteOutcomes() {
        with(installCard()) {
            submit(PassengerStopResult.None)
            node(R.string.passenger_stop_none).performScrollTo().assertIsDisplayed().assert(polite)
            node(R.string.passenger_stop_source_unknown).assertDoesNotExist()
            response = CompletableDeferred()
            submit(PassengerStopResult.Unavailable)
            node(R.string.passenger_stop_unavailable).performScrollTo().assertIsDisplayed().assert(polite)
            node(R.string.passenger_stop_none).assertDoesNotExist()
            assertEquals(2, requests)
        }
    }

    private val polite = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
    private fun node(id: Int) = rule.onNodeWithText(rule.activity.getString(id))

    private fun installCard(): Fixture = Fixture().also { fixture ->
        val route = Route(Polyline(listOf(LatLon(-40.0, -126.0), LatLon(-39.8, -126.0))), emptyList(), 22_239.0, 900.0)
        val state = UiState(route = route, navigating = true, parentScreen = true,
            guidance = GuidanceState(200.0, 0.0, false, 0, 0.0, 20_000.0, false))
        val nav = NavController(rule.activity.application)
        AppNetwork.configure { true }
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                KiloQuestTheme(dark = false) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                        PassengerStopsCard(state, nav) {
                            assertSame(route, it)
                            fixture.requests++
                            fixture.response.await()
                        }
                    }
                }
            }
        }
        node(R.string.passenger_stop_title).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }

    private inner class Fixture {
        var response = CompletableDeferred<PassengerStopResult>()
        var requests = 0

        fun submit(outcome: PassengerStopResult) {
            val button = node(R.string.passenger_stop_search)
            button.performScrollTo().assertIsDisplayed()
            assertTrue(button.fetchSemanticsNode().size.height >= 52)
            button.performClick().assertIsNotEnabled()
            node(R.string.passenger_stop_loading).performScrollTo().assertIsDisplayed().assert(polite)
            rule.runOnIdle { response.complete(outcome) }
            node(R.string.passenger_stop_loading).assertDoesNotExist()
        }
    }
}
