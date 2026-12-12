package app.kiloquest

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.OfflinePack
import app.kiloquest.nav.OfflinePackCodec
import app.kiloquest.nav.PackManeuver
import app.kiloquest.nav.PackQuest
import app.kiloquest.nav.PackToilet
import app.kiloquest.nav.PolylineCodec
import app.kiloquest.ui.KiloQuestTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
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
class SavedPackReadinessTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() = AppNetwork.configure { false }

    private val saved = OfflinePack(
        id = "kq-readiness", name = "Fixture", destinationName = "Fixture end", createdDay = 1,
        shape = PolylineCodec.encode(listOf(LatLon(-40.0, -126.0), LatLon(-39.8, -126.0))),
        lengthMeters = 22_239.0, durationSeconds = 1200.0, mapMb = 82,
        maneuvers = listOf(PackManeuver(4, "Fixture turn", at = 0.0, length = 200.0)),
        quests = listOf(PackQuest("story", "story_pending", "STORY", 100.0, "CHECK"),
            PackQuest("sky", "sky_pending", "SKY", 200.0, "CHECK")),
        toilets = listOf(PackToilet("TOILETS", lat = -39.9, lon = -126.0)),
    )

    @Test fun savedCardChecksActualLocalPayloadOnDemandWithoutOpeningRoute() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val store = OfflineStore(app)
        store.save(saved)
        val nav = NavController(app)
        val prior = nav.state.value
        AppNetwork.configure { error("Offline readiness must not consult network consent or perform a transfer") }
        var observed = 0
        try {
            rule.setContent {
                KiloQuestTheme(dark = false) {
                    Column {
                        SavedPackReadiness(OfflinePackCodec.meta(saved), 0L) {
                            nav.checkSavedPack(it) { route ->
                                assertEquals(-126.0, route.line.points.first().lon, 0.0)
                                observed++
                                OfflineEvidence.PARTIAL
                            }
                        }
                    }
                }
            }
            fun text(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
            fun row(id: Int, status: Int) = rule.onNodeWithText(rule.activity.getString(id, rule.activity.getString(status)))
            text(R.string.pack_check_scope).assertDoesNotExist()
            assertEquals(0, observed)
            text(R.string.pack_check_button).performClick()
            rule.waitUntil(5_000) { observed > 0 }
            row(R.string.pack_check_route, R.string.pack_check_available).assertIsDisplayed()
            row(R.string.pack_check_map, R.string.pack_check_partial).assertIsDisplayed()
            row(R.string.pack_check_quests, R.string.pack_check_partial).assertIsDisplayed()
            row(R.string.pack_check_stops, R.string.pack_check_available).assertIsDisplayed()
            text(R.string.pack_check_prepare).assertIsDisplayed()
            assertSame(prior, nav.state.value)
        } finally {
            store.delete(saved.id)
        }
    }

    @Test fun mapClearAndReplacementCannotReuseOldCardResult() {
        val revision = mutableLongStateOf(0L)
        val card = mutableStateOf(OfflinePackCodec.meta(saved))
        val first = CompletableDeferred<OfflineReadiness>()
        var attempts = 0
        rule.setContent {
            KiloQuestTheme(dark = false) {
                Column {
                    SavedPackReadiness(card.value, revision.longValue) {
                        if (++attempts == 1) first.await() else OfflineReadiness.missing
                    }
                }
            }
        }
        val button = rule.onNodeWithText(rule.activity.getString(R.string.pack_check_button))
        val scope = rule.onNodeWithText(rule.activity.getString(R.string.pack_check_scope))
        button.performClick()
        rule.runOnIdle { revision.longValue++ }
        first.complete(OfflineReadiness(OfflineEvidence.AVAILABLE, OfflineEvidence.AVAILABLE,
            OfflineEvidence.AVAILABLE, OfflineEvidence.AVAILABLE))
        scope.assertDoesNotExist()
        button.performClick()
        scope.assertIsDisplayed()
        rule.runOnIdle { card.value = card.value.copy(id = "changed-route") }
        scope.assertDoesNotExist()
        assertEquals(2, attempts)
    }

    @Test fun matchingPackageIdentityAndGeometryRequiredEvenWhenEstimatedMapSizeIsPositive() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val invalidPacks = listOf(null, saved.copy(id = "other"), saved.copy(shape = "broken"))
        invalidPacks.forEach {
            assertEquals(OfflineReadiness.missing, inspectOfflinePack(ctx, saved.id, it) { error("No valid route") })
        }
        val stripped = saved.copy(maneuvers = emptyList(), quests = emptyList(), toilets = emptyList())
        val result = inspectOfflinePack(ctx, saved.id, stripped) { throw IllegalStateException("Status unavailable") }
        assertEquals(OfflineReadiness(OfflineEvidence.PARTIAL, OfflineEvidence.UNVERIFIED,
            OfflineEvidence.MISSING, OfflineEvidence.MISSING), result)
    }

    @Test fun regionEvidenceNeverTurnsSizeOrAnEmptyCacheIntoAReadyMap() {
        assertEquals(OfflineEvidence.UNVERIFIED, regionEvidence(0, 0, false))
        assertEquals(OfflineEvidence.UNVERIFIED, regionEvidence(3, 0, false))
        assertEquals(OfflineEvidence.PARTIAL, regionEvidence(3, 0, true))
        assertEquals(OfflineEvidence.PARTIAL, regionEvidence(3, 2, true))
        assertEquals(OfflineEvidence.AVAILABLE, regionEvidence(3, 3, true))
    }
}
