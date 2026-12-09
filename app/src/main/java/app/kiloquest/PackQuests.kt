package app.kiloquest

import app.kiloquest.game.Quest
import app.kiloquest.game.QuestKind
import app.kiloquest.game.QuestType
import app.kiloquest.game.WikiStories
import app.kiloquest.nav.PackQuest

/** Umwandlung der Aufgaben fuer das Offline-Paket. Unbekannte Enum-Namen (neuere Version) ergeben null statt Absturz. */
internal object PackQuests {
    fun toPack(q: Quest, offsetMeters: Double = 0.0): PackQuest = WikiStories.forFamily(q).let { safe ->
        PackQuest(
            safe.templateId, safe.textKey, safe.type.name, safe.triggerMeters - offsetMeters,
            safe.kind.name, safe.optionKeys, safe.correctIndex, safe.points, safe.args,
        )
    }

    fun fromPack(p: PackQuest): Quest? {
        val type = runCatching { QuestType.valueOf(p.type) }.getOrNull() ?: return null
        val kind = runCatching { QuestKind.valueOf(p.kind) }.getOrNull() ?: return null
        return WikiStories.forFamily(Quest(p.templateId, p.textKey, type, p.trigger, kind, p.options, p.correct, p.points, p.args))
    }
}
