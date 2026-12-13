package app.kiloquest

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.OfflinePack
import app.kiloquest.nav.OfflinePackCodec
import app.kiloquest.nav.PolylineCodec
import app.kiloquest.ui.KiloQuestTheme
import java.io.File
import java.io.IOException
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
@Config(sdk = [34], application = Application::class, qualifiers = "de-rDE-w390dp-h844dp-port-notnight-mdpi")
class OfflinePackRenameTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() = AppNetwork.configure { false }

    private fun pack(id: String, dest: String = "Originalziel") = OfflinePack(
        id = id, name = "Ursprünglicher Name", destinationName = dest, createdDay = 20_000,
        shape = PolylineCodec.encode(listOf(LatLon(-40.0, -126.0), LatLon(-39.8, -126.0))),
        lengthMeters = 22_239.0, durationSeconds = 1200.0, mapMb = 82,
    )

    @Test fun failedReplaceLeavesPriorAliasAndUnchangedOriginalBytes() {
        val ctx = rule.activity
        val pack = pack("rename-io")
        val store = OfflineStore(ctx)
        store.save(pack)
        val dir = File(ctx.filesDir, "offline-packs")
        val payload = File(dir, "${pack.id}.json")
        val meta = File(dir, "${pack.id}.meta.json")
        val payloadBefore = payload.readBytes()
        val metaBefore = meta.readBytes()
        try {
            assertTrue(store.names(store.list()).isEmpty())
            assertFalse(store.rename("../unsafe", "alias"))
            assertFalse(store.rename("does-not-exist", "alias"))
            assertFalse(store.rename(pack.id, "\t \n"))
            assertTrue(store.rename(pack.id, "  Sommerurlaub\t Rückweg  "))
            assertEquals(mapOf(pack.id to "Sommerurlaub Rückweg"), OfflineStore(ctx).names(store.list()))
            val failure = OfflineStore(ctx) { _, _ -> throw IOException("synthetic disk failure before replacement") }
            assertFalse(failure.rename(pack.id, "Verlorener Name"))
            assertEquals(mapOf(pack.id to "Sommerurlaub Rückweg"), OfflineStore(ctx).names(store.list()))
            assertArrayEquals(payloadBefore, payload.readBytes())
            assertArrayEquals(metaBefore, meta.readBytes())
            assertEquals(pack, store.load(pack.id))
            assertEquals(listOf(OfflinePackCodec.meta(pack)), store.list())
            assertTrue(dir.listFiles().orEmpty().none { it.name.startsWith("alias-") })
        } finally {
            store.delete(pack.id)
        }
        assertFalse(File(dir, "${pack.id}.alias").exists())
    }

    @Test fun tripsListRenameKeepsBothDestinationsAndRestoresNameOnNewController() {
        val app = rule.activity.application
        val store = OfflineStore(app)
        val first = pack("rename-first", "Original Eifel")
        val second = pack("rename-second", "Original Münster")
        store.save(first)
        store.save(second)
        assertTrue(store.rename(second.id, "Sommerurlaub"))
        val nav = NavController(app)
        val before = nav.state.value
        AppNetwork.configure { error("Package rename cannot consult network") }
        try {
            rule.setContent {
                val state by nav.state.collectAsState()
                KiloQuestTheme(dark = false) { TripScreen(state, nav) }
            }
            val rename = rule.onAllNodes(androidx.compose.ui.test.hasText(rule.activity.getString(R.string.pack_alias_change)))
            // Cards are in saved order; only the second package already has the desired alias.
            val matchingRename = rename[before.packs.indexOfFirst { it.id == first.id }]
            matchingRename.performScrollTo().assertIsDisplayed().performClick()
            val field = rule.onNode(hasSetTextAction() and androidx.compose.ui.test.hasText(rule.activity.getString(R.string.pack_alias_name)))
            field.performTextReplacement("   ")
            val save = rule.onNodeWithText(rule.activity.getString(R.string.pack_alias_save))
            save.performScrollTo().assertIsNotEnabled()
            field.performTextReplacement("  Sommerurlaub ")
            save.performScrollTo().performClick()
            rule.waitUntil(5_000) { nav.state.value.packAliases[first.id] == "Sommerurlaub" }
            rule.onNodeWithText("Original Eifel", substring = true).performScrollTo().assertIsDisplayed()
            rule.onNodeWithText("Original Münster", substring = true).performScrollTo().assertIsDisplayed()
            assertEquals(2, rule.onAllNodes(androidx.compose.ui.test.hasText("Sommerurlaub")).fetchSemanticsNodes().size)
            assertEquals(before, nav.state.value.copy(packAliases = before.packAliases))
            val fresh = NavController(app).state.value
            assertEquals(setOf(first.id, second.id), fresh.packAliases.keys)
            assertTrue(fresh.packAliases.values.all { it == "Sommerurlaub" })
            assertEquals(first, store.load(first.id))
            assertEquals(second, store.load(second.id))
        } finally {
            store.delete(first.id)
            store.delete(second.id)
        }
    }
}
