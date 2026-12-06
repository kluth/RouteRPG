package app.kiloquest.link

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** Surgical migration for the existing 'devices' preference; null means keep the original bytes. */
object LegacyCopilotAgeMigration {
    fun sanitizedDevicesOrNull(raw: String): String? {
        val records = try {
            Json.parseToJsonElement(raw) as? JsonArray ?: return null
        } catch (_: SerializationException) {
            return null
        }
        if (!records.hasJsonValues()) return null
        var changed = false
        val addresses = mutableSetOf<String>()
        val players = mutableSetOf<Int>()
        val updated = records.map { item ->
            val record = item as? JsonObject ?: return null
            val address = record.string("a")?.takeIf(String::isNotBlank) ?: return null
            if (!addresses.add(address)) return null
            record.string("n") ?: return null
            val role = record.string("r") ?: return null
            val player = (record["p"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
                ?: return null
            val age = record.string("g") ?: return null
            when (role) {
                "KID" -> {
                    if (player !in 0..3 || !players.add(player)) return null
                    record
                }
                "COPILOT" -> {
                    if (player != -1) return null
                    if (age == "UNKNOWN") record else {
                        changed = true
                        JsonObject(record + ("g" to JsonPrimitive("UNKNOWN")))
                    }
                }
                else -> return null
            }
        }
        return if (changed) JsonArray(updated).toString() else null
    }

    // The tree reader may retain an unquoted malformed token as a primitive. Refuse
    // a rewrite even when that token is in an unrelated field.
    private val jsonLiteral = Regex("""(?:null|true|false|-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?)""")

    private fun JsonElement.hasJsonValues(): Boolean = when (this) {
        is JsonArray -> all { it.hasJsonValues() }
        is JsonObject -> values.all { it.hasJsonValues() }
        is JsonPrimitive -> isString || jsonLiteral.matches(content)
    }

    private fun JsonObject.string(key: String): String? =
        (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
}
