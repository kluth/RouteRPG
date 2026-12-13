package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.kiloquest.nav.OfflinePack
import app.kiloquest.nav.OfflinePackCodec
import app.kiloquest.ui.KiloQuestTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class SavedPackReadinessLayoutTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(qualifiers = "de-rDE-w320dp-h480dp-port-notnight-mdpi")
    fun germanNarrowTwoXHasStableCheckAndDistinctOfflineStates() = verify()

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h480dp-port-notnight-mdpi")
    fun englishNarrowTwoXHasStableCheckAndDistinctOfflineStates() = verify()

    private fun verify() {
        RuntimeEnvironment.setFontScale(2f)
        assertEquals(2f, rule.activity.resources.configuration.fontScale)
        val pack = OfflinePack(id = "a11y-fixture", name = "Fixture", destinationName = "Fixture",
            createdDay = 1, shape = "", lengthMeters = 200.0, durationSeconds = 120.0, mapMb = 82)
        val response = CompletableDeferred<OfflineReadiness>()
        var attempts = 0
        rule.setContent {
            KiloQuestTheme(dark = false) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                    SavedPackReadiness(OfflinePackCodec.meta(pack), 0L) {
                        assertEquals(pack.id, it)
                        attempts++
                        response.await()
                    }
                }
            }
        }
        fun string(id: Int) = rule.activity.getString(id)
        val polite = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
        val check = rule.onNodeWithText(string(R.string.pack_check_button)).assertIsDisplayed()
        assertTrue(check.fetchSemanticsNode().size.height >= 48)
        assertEquals(0, attempts)
        check.performClick().assertIsNotEnabled()
        val progress = rule.onNodeWithText(string(R.string.pack_check_running)).assertIsDisplayed().assert(polite)
        val liveNodeId = progress.fetchSemanticsNode().id
        rule.runOnIdle {
            response.complete(OfflineReadiness(OfflineEvidence.AVAILABLE, OfflineEvidence.UNVERIFIED,
                OfflineEvidence.PARTIAL, OfflineEvidence.MISSING))
        }
        check.assertIsEnabled()
        progress.assertDoesNotExist()
        val expected = listOf(
            R.string.pack_check_route to R.string.pack_check_available,
            R.string.pack_check_map to R.string.pack_check_unverified,
            R.string.pack_check_quests to R.string.pack_check_partial,
            R.string.pack_check_stops to R.string.pack_check_missing,
        ).map { (label, state) -> rule.activity.getString(label, string(state)) }
        val grouped = rule.onNodeWithText(expected.first()).assert(polite).fetchSemanticsNode()
        assertEquals(liveNodeId, grouped.id)
        assertEquals(expected, grouped.config[SemanticsProperties.Text].map { it.text })
        expected.forEach { rule.onNodeWithText(it, useUnmergedTree = true).performScrollTo().assertIsDisplayed() }
        rule.onNodeWithText(string(R.string.pack_check_scope)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(string(R.string.pack_check_prepare)).performScrollTo().assertIsDisplayed()
        assertEquals(1, attempts)
    }
}
