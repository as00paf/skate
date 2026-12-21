package com.pafoid.skate.engine.gameplay.quests

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class QuestJournalTest {
    private val set = QuestSet(
        listOf(
            QuestDefinition("a", "a.t", "a.d", objectives = listOf(ObjectiveDefinition("x", "x.d", goal = 2))),
            QuestDefinition("b", "b.t", "b.d", objectives = listOf(ObjectiveDefinition("y", "y.d", hidden = true))),
            QuestDefinition("secret", "s.t", "s.d", hidden = true),
            QuestDefinition("later", "l.t", "l.d", requires = listOf("a")),
        ),
    )
    private val service = QuestService().also { it.define(set) }
    private val journal = QuestJournal(service)

    @Test
    fun QuestJournal_ListsVisibleQuestsAndMasksHiddenOnes() {
        assertEquals(listOf("a", "b"), journal.entries().map { it.id })
        service.start("secret")
        assertEquals(listOf("a", "b", "secret"), journal.entries().map { it.id })
        service.start("b")
        assertEquals(0, journal.entries(QuestState.ACTIVE).first { it.id == "b" }.objectives.size)
        service.complete("b", "y")
        assertEquals("y", journal.entries(QuestState.COMPLETED).single { it.id == "b" }.objectives.single().id)
    }

    @Test
    fun QuestJournal_TrackedFollowsPinOrFirstActive() {
        assertNull(journal.tracked)
        service.start("a")
        service.start("b")
        assertEquals("a", journal.tracked?.id)
        journal.track("b")
        assertEquals("b", journal.tracked?.id)
        service.fail("b")
        assertEquals("a", journal.tracked?.id)
        service.report("a", "x")
        assertEquals(1, journal.tracked?.objectives?.single()?.value)
    }
}
