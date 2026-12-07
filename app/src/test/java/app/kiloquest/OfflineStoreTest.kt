package app.kiloquest

import app.kiloquest.nav.OfflinePack
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OfflineStoreTest {
    @get:Rule val folder = TemporaryFolder()

    private fun pack(id: String) = OfflinePack(
        id = id, name = "Fixture", destinationName = "Destination", createdDay = 20_000,
        shape = "", lengthMeters = 1.0, durationSeconds = 1.0,
    )

    @Test fun failedDataRenameDoesNotPublishNewMetadataOrChangeExistingPack() {
        val dir = folder.newFolder()
        val previous = pack("previous")
        val store = OfflineStore(dir)
        store.save(previous)
        val blocked = File(dir, "replacement.json").apply { check(mkdir()) }
        File(blocked, "keep").writeText("fixture")

        assertThrows(IOException::class.java) { store.save(pack("replacement")) }

        assertEquals(previous, store.load("previous"))
        assertEquals(listOf("previous"), store.list().map { it.id })
        assertNull(store.load("replacement"))
        assertFalse(File(dir, "replacement.meta.json").exists())
        assertTrue(File(blocked, "keep").isFile)
        assertFalse(dir.listFiles().orEmpty().any { it.name.endsWith(".tmp") })
    }

    @Test fun failedMetadataRenameDoesNotIndexIncompleteReplacementOrDeleteFinalFiles() {
        val dir = folder.newFolder()
        val previous = pack("previous")
        val store = OfflineStore(dir)
        store.save(previous)
        val blocked = File(dir, "replacement.meta.json").apply { check(mkdir()) }
        File(blocked, "keep").writeText("fixture")

        assertThrows(IOException::class.java) { store.save(pack("replacement")) }

        assertEquals(previous, store.load("previous"))
        assertEquals(listOf("previous"), store.list().map { it.id })
        assertTrue(File(dir, "replacement.json").isFile)
        assertTrue(File(blocked, "keep").isFile)
        assertFalse(dir.listFiles().orEmpty().any { it.name.endsWith(".tmp") })
    }
}
