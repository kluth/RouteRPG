package app.kiloquest

import app.kiloquest.game.AgeBand
import app.kiloquest.game.Quest
import app.kiloquest.game.QuestKind
import app.kiloquest.game.QuestType
import app.kiloquest.game.RouteFacts
import app.kiloquest.game.WikiStories
import app.kiloquest.link.QuestDto
import app.kiloquest.link.Role
import app.kiloquest.link.Snapshot
import app.kiloquest.link.toDto
import app.kiloquest.link.toExtrasDto
import app.kiloquest.link.toSnapshot
import app.kiloquest.link.toUiState
import app.kiloquest.nav.PackQuest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class FamilyWikiBoundaryTest {
    private val raw = Quest(
        templateId = "story_2", textKey = WikiStories.TEXT_KEY, type = QuestType.STORY, triggerMeters = 3600.0,
        kind = QuestKind.CHOICE, optionKeys = listOf("RAW_OPTION"), correctIndex = 0, points = 17,
        args = listOf("RAW_ARTICLE_TITLE", "RAW_ARTICLE_EXTRACT"),
    )

    @Test
    fun legacyResolvedAndPendingStoryBecomeALocalWindowTask() {
        for (key in listOf(WikiStories.TEXT_KEY, WikiStories.PENDING_KEY, WikiStories.SOURCE_KEY)) {
            val safe = WikiStories.forFamily(raw.copy(textKey = key))
            assertEquals(RouteFacts.FALLBACK_KEY, safe.textKey)
            assertEquals(QuestKind.CHECK, safe.kind)
            assertEquals(emptyList<String>(), safe.args)
            assertEquals(emptyList<String>(), safe.optionKeys)
            assertEquals(-1, safe.correctIndex)
            assertEquals(raw.points, safe.points)
            assertEquals(raw.triggerMeters, safe.triggerMeters, 0.0)
            assertSame(safe, WikiStories.forFamily(safe))
        }
    }

    @Test
    fun existingOfflinePackCannotRestoreAnOldWikiExtract() {
        val p = PackQuest(raw.templateId, raw.textKey, raw.type.name, raw.triggerMeters, raw.kind.name,
            raw.optionKeys, raw.correctIndex, raw.points, raw.args)
        val restored = checkNotNull(PackQuests.fromPack(p))
        assertEquals(WikiStories.forFamily(raw), restored)
        val generated = PackQuests.toPack(raw)
        assertEquals(RouteFacts.FALLBACK_KEY, generated.textKey)
        assertEquals(emptyList<String>(), generated.args)
        assertEquals(emptyList<String>(), generated.options)
    }

    @Test
    fun legacyHostCannotRenderWikiExtractInLinkedChildsCurrentQuestOrPlan() {
        val dto = QuestDto(raw.templateId, raw.textKey, raw.type.name, raw.kind.name, raw.optionKeys, raw.args, raw.points, raw.triggerMeters)
        val legacy = Snapshot(seq = 1, quest = dto, plan = listOf(dto))
        val screen = legacy.toUiState(AgeBand.MINI)
        assertEquals(WikiStories.forFamily(raw), screen.quest)
        assertEquals(listOf(WikiStories.forFamily(raw)), screen.plan)
    }

    @Test
    fun familySnapshotsDoNotSendOldWikiExtractEvenFromAnAdultHost() {
        val host = UiState(quest = raw, plan = listOf(raw))
        for (role in listOf(Role.KID, Role.COPILOT)) {
            val sent = host.toSnapshot(role, 0, 1) { "rest stop" }
            assertEquals(WikiStories.forFamily(raw).toDto(), sent.quest)
            assertEquals(listOf(WikiStories.forFamily(raw).toDto()), sent.plan)
            assertEquals(emptyList<String>(), sent.quest?.args)
        }
        assertNull(UiState().toSnapshot(Role.KID, 0, 2) { "rest stop" }.quest)
    }

    @Test
    fun modernHostStillReportsAStopoverWithoutAnUnreviewedStory() {
        val x = UiState(stopover = StopoverState("family stop", StopoverPhase.ARRIVED)).toExtrasDto()
        assertEquals("family stop", x.stopoverLabel)
        assertEquals(true, x.stopoverArrived)
        assertNull(x.stopoverStory)
    }

    @Test
    fun authoredLocalQuestAndCallerProvidedArgsAreUnchanged() {
        val child = raw.copy(templateId = "look", textKey = "local_look_out", args = listOf("nearby bridge"))
        assertSame(child, WikiStories.forFamily(child))
    }
}
