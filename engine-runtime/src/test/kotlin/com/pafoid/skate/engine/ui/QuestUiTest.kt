package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.gameplay.quests.ObjectiveDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestJournal
import com.pafoid.skate.engine.gameplay.quests.QuestService
import com.pafoid.skate.engine.gameplay.quests.QuestSet
import com.pafoid.skate.engine.requireComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class QuestUiTest {
    private val events = EventSystem()
    private val service = QuestService(publish = { events.publish(it) }).also {
        it.define(
            QuestSet(
                listOf(
                    QuestDefinition("a", "a.t", "a.d", objectives = listOf(ObjectiveDefinition("x", "x.d", goal = 2))),
                    QuestDefinition("b", "b.t", "b.d"),
                ),
            ),
        )
    }
    private val journal = QuestJournal(service)

    @Test
    fun QuestRows_JournalGroupsByStateAndListsActiveObjectives() {
        service.start("a")
        val rows = QuestRows.journal(journal)
        val keys = listOf(QuestRows.ACTIVE_KEY, QuestRows.OBJECTIVE_KEY, QuestRows.AVAILABLE_KEY)
        assertEquals(keys, rows.map { it.key })
        assertEquals(listOf("@x.d", "0", "2"), rows[1].args)
        assertEquals(QuestRows.TRACKER_EMPTY_KEY, QuestRows.tracker(QuestJournal(QuestService())).single().key)
    }

    @Test
    fun QuestUiSystem_RefreshesWidgetsAndToastsQuestEvents() {
        val settings = AchievementToastSettings(holdSeconds = 2f, slideSeconds = 1f)
        val system = QuestUiSystem(events, service, journal, settings)
        val scene = Scene("Level")
        val list = QuestJournalWidget.create(journal)
        val tracker = QuestTrackerWidget.create(journal)
        scene.addChild(list)
        scene.addChild(tracker)
        system.init(scene)
        service.start("a")
        service.report("a", "x")
        assertEquals(QuestRows.ACTIVE_KEY, list.requireComponent<UIListComponent>().shownItems.first().key)
        val trackerList = tracker.children.first().requireComponent<UIListComponent>()
        assertEquals("1", trackerList.shownItems[1].args[1])

        system.update(0.1f)
        val canvas = system.overlay.requireComponent<UICanvasComponent>()
        assertTrue(canvas.visible)
        val panel = system.overlay.children.first()
        val header = panel.children.first { it.name == "Header" }.requireComponent<UITextComponent>()
        assertEquals(QuestUiSystem.STARTED_KEY, header.key)
        system.update(10f)
        assertFalse(canvas.visible)
    }
}
