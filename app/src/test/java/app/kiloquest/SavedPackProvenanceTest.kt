package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.OfflinePack
import app.kiloquest.nav.OfflinePackCodec
import app.kiloquest.nav.PolylineCodec
import app.kiloquest.ui.KiloQuestTheme
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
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
@Config(sdk = [34], application = Application::class, qualifiers = "de-rDE-w360dp-h640dp-port-notnight-mdpi")
class SavedPackProvenanceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() = AppNetwork.configure { false }

    @Test fun epochEvidenceNeverPromisesFreshSources() {
        val today = LocalDate.of(2026, 12, 12)
        val old = LocalDate.of(2024, 3, 10)
        assertEquals(PackCreationDay.Missing, packCreationDay(0, today))
        assertEquals(PackCreationDay.ClockMismatch, packCreationDay(-1, today))
        assertEquals(PackCreationDay.ClockMismatch, packCreationDay(today.toEpochDay().toInt() + 1, today))
        assertEquals(PackCreationDay.Reported(old), packCreationDay(old.toEpochDay().toInt(), today))
        assertEquals(PackCreationDay.Reported(today), packCreationDay(today.toEpochDay().toInt(), today))
    }

    @Test fun actualTripsShowsMissingFutureAndOldNotesWithoutCheckingOrDeleting() {
        val ctx = rule.activity.application
        val local = OfflineStore(ctx)
        val today = LocalDate.now()
        val oldDay = today.minusYears(2)
        fun fixture(id: String, dest: String, day: Int) = OfflinePack(
            id = id, name = "Paket $dest", destinationName = dest, createdDay = day,
            shape = PolylineCodec.encode(listOf(LatLon(-40.0, -126.0), LatLon(-39.8, -126.0))),
            lengthMeters = 22_239.0, durationSeconds = 1200.0, mapMb = 82,
        )
        val old = fixture("age-old", "Alt", oldDay.toEpochDay().toInt())
        val future = fixture("age-future", "Zukunft", today.plusDays(2).toEpochDay().toInt())
        val missing = fixture("age-missing", "Ohne Datum", 0)
        val packages = listOf(old, future, missing)
        packages.forEach(local::save)
        val dir = File(ctx.filesDir, "offline-packs")
        // Simulate older on-disk files without the field, not a malformed placeholder label.
        for (f in listOf(File(dir, "age-missing.json"), File(dir, "age-missing.meta.json"))) {
            val encoded = f.readText()
            assertTrue(encoded.contains("\"createdDay\":0,"))
            f.writeText(encoded.replace("\"createdDay\":0,", ""))
        }
        val originalFiles = dir.listFiles().orEmpty().associate { it.name to it.readBytes().toList() }
        val nav = NavController(ctx)
        val prior = nav.state.value
        AppNetwork.configure { error("Package age display must not contact the network") }
        try {
            rule.setContent { KiloQuestTheme(dark = false) { TripScreen(prior, nav) } }
            val locale = rule.activity.resources.configuration.locales[0]
            val stamp = oldDay.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale))
            rule.onNodeWithText(rule.activity.getString(R.string.pack_alias_original, old.destinationName, stamp))
                .performScrollTo().assertIsDisplayed()
            rule.onNodeWithText(rule.activity.getString(R.string.pack_alias_original, missing.destinationName,
                rule.activity.getString(R.string.pack_age_not_recorded))).performScrollTo().assertIsDisplayed()
            rule.onNodeWithText(rule.activity.getString(R.string.pack_alias_original, future.destinationName,
                rule.activity.getString(R.string.pack_age_inconsistent))).performScrollTo().assertIsDisplayed()
            rule.onNodeWithText(rule.activity.getString(R.string.pack_age_check_clock)).performScrollTo().assertIsDisplayed()
            val source = rule.onAllNodes(androidx.compose.ui.test.hasText(rule.activity.getString(R.string.pack_age_source_unknown)))
            assertEquals(3, source.fetchSemanticsNodes().size)
            repeat(3) { source[it].performScrollTo().assertIsDisplayed() }
            assertEquals(packages.toSet(), packages.map { local.load(it.id) }.toSet())
            assertEquals(originalFiles, dir.listFiles().orEmpty().associate { it.name to it.readBytes().toList() })
            assertSame(prior, nav.state.value)
        } finally {
            packages.forEach { local.delete(it.id) }
        }
    }
}
