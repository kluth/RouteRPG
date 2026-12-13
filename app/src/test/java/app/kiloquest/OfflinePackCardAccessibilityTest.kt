package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.OfflinePack
import app.kiloquest.nav.PolylineCodec
import app.kiloquest.ui.KiloQuestTheme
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
class OfflinePackCardAccessibilityTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() = AppNetwork.configure { false }

    @Test
    @Config(qualifiers = "de-rDE-w320dp-h480dp-port-notnight-mdpi")
    fun germanSmallPortrait() = checkCard()

    @Test
    @Config(qualifiers = "en-w480dp-h300dp-land-notnight-mdpi")
    fun englishSmallLandscape() = checkCard()

    private fun checkCard() {
        val app = rule.activity.application
        val pack = OfflinePack(
            id = "qa-pack-card",
            name = "Test pack",
            destinationName = "Original synthetic destination",
            createdDay = 0,
            shape = PolylineCodec.encode(listOf(LatLon(-40.0, -126.0), LatLon(-39.8, -126.0))),
            lengthMeters = 22_239.0,
            durationSeconds = 1200.0,
            mapMb = 82,
        )
        val store = OfflineStore(app)
        store.save(pack)
        assertTrue(store.rename(pack.id, "Test alias"))
        val nav = NavController(app)
        AppNetwork.configure { error("Offline card preview must not use the network") }
        try {
            rule.setContent {
                val state by nav.state.collectAsState()
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                    KiloQuestTheme(dark = false) { TripScreen(state, nav) }
                }
            }
            fun text(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
            val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
            rule.onNodeWithText("Test alias").assert(heading).assertHasNoClickAction()
                .performScrollTo().assertIsDisplayed()
            val unknownCreationDay = rule.activity.getString(R.string.pack_age_not_recorded)
            val provenance = rule.activity.getString(R.string.pack_alias_original, pack.destinationName, unknownCreationDay)
            rule.onNodeWithText(provenance).assert(!heading).performScrollTo().assertIsDisplayed()
            text(R.string.pack_age_source_unknown).assert(!heading).performScrollTo().assertIsDisplayed()

            for (action in listOf(R.string.packs_navigate, R.string.packs_delete)) {
                text(action).performScrollTo().assertIsDisplayed().assertHasClickAction()
                    .assertHeightIsAtLeast(48.dp)
            }
            assertEquals(pack, store.load(pack.id))
            assertEquals(mapOf(pack.id to "Test alias"), nav.state.value.packAliases)
            assertFalse(nav.state.value.navigating)
        } finally {
            store.delete(pack.id)
        }
    }
}
