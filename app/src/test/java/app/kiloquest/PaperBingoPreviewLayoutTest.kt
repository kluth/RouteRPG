package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.kiloquest.ui.KiloQuestTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class PaperBingoPreviewLayoutTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(qualifiers = "de-rDE-w320dp-h480dp-port-notnight-mdpi")
    fun narrowGermanPortraitAtTwoXExposesEveryCellOnceAndPermitsDismissal() = verify()

    @Test
    @Config(qualifiers = "en-rUS-w480dp-h300dp-land-notnight-mdpi")
    fun shortEnglishLandscapeAtTwoXKeepsActionsAndPrintErrorVisible() = verify()

    private fun verify() {
        var received: PaperBingoSheet? = null
        var printRequests = 0
        // The separate Android Dialog window resolves font scaling from resources,
        // not an injected CompositionLocal from the Activity's view tree.
        RuntimeEnvironment.setFontScale(2f)
        assertEquals(2f, rule.activity.resources.configuration.fontScale)
        rule.setContent {
            KiloQuestTheme(dark = true) {
                PaperBingoEntry(true, { true }) {
                    printRequests++
                    received = it
                    false
                }
            }
        }
        fun node(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
        node(R.string.paper_bingo_open).performClick()
        node(R.string.paper_bingo_title).assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        val print = node(R.string.paper_bingo_print).assertIsDisplayed()
        val close = node(R.string.paper_bingo_close).assertIsDisplayed()
        assertTrue(print.fetchSemanticsNode().size.height >= 48)
        assertTrue(close.fetchSemanticsNode().size.height >= 48)
        assertEquals(0, printRequests)
        print.performClick()
        val sheet = requireNotNull(received)
        assertEquals(1, printRequests)
        assertEquals(9, sheet.cells.size)
        val cells = sheet.cells.map { cell -> rule.onNode(hasText(cell.code) and hasText(cell.country)) }
        val positions = cells.map { cell ->
            val geometry = cell.performScrollTo().assertIsDisplayed().fetchSemanticsNode()
            assertTrue("Cell is too narrow: ${geometry.size}", geometry.size.width >= 150)
            geometry.positionInRoot.x
        }
        assertEquals("Visible cell x coordinates", 1, positions.distinct().size)
        node(R.string.paper_bingo_unavailable).performScrollTo().assertIsDisplayed().assert(
            SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
        )
        print.assertIsDisplayed()
        close.assertIsDisplayed().performClick()
        node(R.string.paper_bingo_title).assertDoesNotExist()
        assertEquals(1, printRequests)
    }
}
