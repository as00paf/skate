package com.pafoid.skate.engine.gameplay.quests

import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.events.Event
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class QuestServiceTest {
    private val events = mutableListOf<Event>()
    private val warnings = mutableListOf<String>()
    private val set = QuestSet(
        listOf(
            QuestDefinition(
                "stars",
                "q.stars",
                "q.stars.d",
                objectives = listOf(
                    ObjectiveDefinition("collect", "o.collect", goal = 3, stat = "stars"),
                    ObjectiveDefinition("reach", "o.reach"),
                    ObjectiveDefinition("bonus", "o.bonus", optional = true),
                ),
            ),
            QuestDefinition("next", "q.next", "q.next.d", requires = listOf("stars"), autoStart = true),
        ),
    )

    private fun service() = QuestService({ events += it }, { warnings += it }).also { it.define(set) }

    @Test
    fun Quests_StartRequiresAvailableAndRequirementsLock() {
        val service = service()
        assertEquals(QuestState.AVAILABLE, service.state("stars"))
        assertEquals(QuestState.LOCKED, service.state("next"))
        service.start("next")
        assertEquals(QuestState.LOCKED, service.state("next"))
        service.start("stars")
        service.start("stars")
        assertEquals(1, events.count { it is QuestStarted })
    }

    @Test
    fun Quests_OrderedObjectivesAcceptProgressInSequence() {
        val service = service()
        service.start("stars")
        service.complete("stars", "reach")
        assertFalse(service.isObjectiveDone("stars", "reach"))
        service.report("stars", "collect", 5)
        assertEquals(3, service.progress("stars", "collect"))
        service.complete("stars", "reach")
        assertEquals(QuestState.COMPLETED, service.state("stars"))
        assertEquals(1, events.count { it is QuestCompleted && it.quest.id == "stars" })
    }

    @Test
    fun Quests_CompletionStartsAutoStartDependents() {
        val service = service()
        service.start("stars")
        repeat(3) { service.addStat("stars") }
        service.complete("stars", "reach")
        assertEquals(QuestState.COMPLETED, service.state("next"))
        assertTrue(events.any { it is QuestStarted && it.quest.id == "next" })
    }

    @Test
    fun Quests_StatCarriedBeforeStartCountsOnStart() {
        val service = service()
        service.addStat("stars", 2)
        service.start("stars")
        assertEquals(2, service.progress("stars", "collect"))
    }

    @Test
    fun Quests_FailAndAbandon() {
        val service = service()
        service.start("stars")
        service.report("stars", "collect")
        service.fail("stars")
        assertEquals(QuestState.FAILED, service.state("stars"))
        service.abandon("stars")
        assertEquals(QuestState.AVAILABLE, service.state("stars"))
        assertEquals(0, service.progress("stars", "collect"))
    }

    @Test
    fun Quests_UnknownIdsWarnOnce() {
        val service = service()
        service.start("nope")
        service.start("nope")
        service.report("stars", "nope")
        assertEquals(2, warnings.size)
    }

    @Test
    fun Quests_SaveRoundTripKeepsStateAndDropsRemovedQuests() {
        val service = service()
        service.start("stars")
        service.report("stars", "collect", 2)
        val save = SaveGame().also(service::write)

        val loaded = service()
        loaded.read(save)
        assertEquals(QuestState.ACTIVE, loaded.state("stars"))
        assertEquals(2, loaded.progress("stars", "collect"))

        val fewer = QuestService()
        fewer.define(QuestSet(listOf(QuestDefinition("next", "t", "d"))))
        fewer.read(save)
        assertEquals(QuestState.AVAILABLE, fewer.state("next"))
        assertEquals(0, fewer.progress("stars", "collect"))
    }

    @Test
    fun Quests_InvalidSetIsRejected() {
        val bad = QuestSet(
            listOf(
                QuestDefinition("a", "t", "d", requires = listOf("b")),
                QuestDefinition("b", "t", "d", requires = listOf("a")),
            ),
        )
        assertTrue(bad.validate().isNotEmpty())
        val service = QuestService(warn = { warnings += it })
        service.define(bad)
        assertTrue(service.all.isEmpty())
        assertEquals(1, warnings.size)
    }

    @Test
    fun Quests_SetRoundTripsThroughJson() {
        assertEquals(set, QuestSet.decode(set.encode()))
    }
}
