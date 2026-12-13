package app.kiloquest

import android.content.Context
import app.kiloquest.nav.OfflinePack
import app.kiloquest.nav.OfflinePackCodec
import app.kiloquest.nav.OfflinePackMeta
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Speichert Offline-Pakete als Dateien im App-Speicher (`offline-packs/<id>.json` plus kleine `.meta.json`). */
class OfflineStore internal constructor(
    context: Context,
    private val moveName: (File, File) -> Unit,
) {
    constructor(context: Context) : this(context, { temp, target ->
        Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    })
    private val dir = File(context.filesDir, "offline-packs").apply { mkdirs() }

    private fun safe(id: String) = id.takeIf { Regex("[A-Za-z0-9-]{1,64}").matches(it) }

    @Synchronized
    fun save(p: OfflinePack) {
        val id = safe(p.id) ?: return
        // Erst in eine Temp-Datei, dann umbenennen: ein Abbruch hinterlaesst kein halbes Paket
        val data = File(dir, "$id.json.tmp").also { it.writeText(OfflinePackCodec.encode(p), Charsets.UTF_8) }
        data.renameTo(File(dir, "$id.json"))
        File(dir, "$id.meta.json").writeText(OfflinePackCodec.encodeMeta(OfflinePackCodec.meta(p)), Charsets.UTF_8)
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

    internal fun names(packs: List<OfflinePackMeta>): Map<String, String> =
        packs.mapNotNull { pack ->
            val id = safe(pack.id) ?: return@mapNotNull null
            val file = File(dir, "$id.alias")
            val name = runCatching {
                if (file.isFile && file.length() in 1..320) normalizedPackName(file.readText()) else null
            }.getOrNull()
            name?.let { id to it }
        }.toMap()

    /** Separate display-only sidecar. A failed disk sync or atomic replace leaves the old name intact. */
    @Synchronized
    internal fun rename(id: String, raw: String): Boolean {
        val safeId = safe(id) ?: return false
        val name = normalizedPackName(raw) ?: return false
        if (!File(dir, "$safeId.json").isFile || !File(dir, "$safeId.meta.json").isFile) return false
        return runCatching {
            val temp = File.createTempFile("alias-", ".tmp", dir)
            try {
                FileOutputStream(temp).use { stream ->
                    stream.write(name.toByteArray(Charsets.UTF_8))
                    stream.fd.sync()
                }
                moveName(temp, File(dir, "$safeId.alias"))
            } finally {
                temp.delete()
            }
        }.isSuccess
    }

    @Synchronized
    fun delete(id: String) {
        val s = safe(id) ?: return
        File(dir, "$s.json").delete()
        File(dir, "$s.meta.json").delete()
        File(dir, "$s.alias").delete()
    }
}

internal fun normalizedPackName(raw: String): String? =
    raw.trim().replace(Regex("[\\p{Z}\\s]+"), " ")
        .takeIf { it.isNotBlank() && it.length <= 80 && it.none(Char::isISOControl) }
