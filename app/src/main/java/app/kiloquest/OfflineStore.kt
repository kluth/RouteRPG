package app.kiloquest

import android.content.Context
import app.kiloquest.nav.OfflinePack
import app.kiloquest.nav.OfflinePackCodec
import app.kiloquest.nav.OfflinePackMeta
import java.io.File
import java.io.IOException

/** Speichert Offline-Pakete als Dateien im App-Speicher (`offline-packs/<id>.json` plus kleine `.meta.json`). */
class OfflineStore internal constructor(private val dir: File) {
    constructor(context: Context) : this(File(context.filesDir, "offline-packs"))

    init { dir.mkdirs() }

    private fun safe(id: String) = id.takeIf { Regex("[A-Za-z0-9-]{1,64}").matches(it) }

    fun save(p: OfflinePack) {
        val id = safe(p.id) ?: throw IOException("Invalid offline pack ID")
        val data = File.createTempFile("$id-data-", ".tmp", dir)
        var meta: File? = null
        try {
            val stagedMeta = File.createTempFile("$id-meta-", ".tmp", dir).also { meta = it }
            data.writeText(OfflinePackCodec.encode(p), Charsets.UTF_8)
            stagedMeta.writeText(OfflinePackCodec.encodeMeta(OfflinePackCodec.meta(p)), Charsets.UTF_8)
            if (!data.renameTo(File(dir, "$id.json"))) {
                throw IOException("Could not publish offline pack data")
            }
            // Publish the index entry last. The two renames are not a single transaction.
            if (!stagedMeta.renameTo(File(dir, "$id.meta.json"))) {
                throw IOException("Could not publish offline pack metadata")
            }
        } finally {
            // Clean only this request's staging files; never delete existing final files.
            data.delete()
            meta?.delete()
        }
    }

    fun list(): List<OfflinePackMeta> =
        dir.listFiles { f -> f.name.endsWith(".meta.json") }.orEmpty()
            .mapNotNull { OfflinePackCodec.decodeMeta(runCatching { it.readText(Charsets.UTF_8) }.getOrNull()) }
            .filter { File(dir, "${it.id}.json").exists() }
            .sortedByDescending { it.createdDay }

    fun load(id: String): OfflinePack? {
        val s = safe(id) ?: return null
        val f = File(dir, "$s.json")
        return if (f.exists()) OfflinePackCodec.decode(runCatching { f.readText(Charsets.UTF_8) }.getOrNull()) else null
    }

    fun delete(id: String) {
        val s = safe(id) ?: return
        File(dir, "$s.json").delete()
        File(dir, "$s.meta.json").delete()
    }
}
