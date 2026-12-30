package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.gameplay.quests.ObjectiveDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestJournal
import com.pafoid.skate.engine.gameplay.quests.QuestService
import com.pafoid.skate.engine.gameplay.quests.QuestSet
import com.pafoid.skate.engine.render.ui.UiDrawList
import com.pafoid.skate.engine.render.ui.UiFont
import com.pafoid.skate.engine.render.ui.wrapTextLines
import com.pafoid.skate.engine.requireComponent
import io.mockk.every
import io.mockk.mockk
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

    @Test
    fun QuestToast_ShowsTheWholeOfALongMessage() {
        val title = "The very long hunt for every last orb of the old plaza"
        val english = "Collect the three orbs and bring them to the pad."
        val french = "Ramassez les trois orbes et apportez-les sur la plaque."
        val grown = "$french $french $french"
        for ((quest, message, lines) in listOf(
            Triple("Orbs", "Short.", 1), Triple("Orbs", english, 2), Triple("Orbs", french, 2), Triple(title, grown, 6),
        )) {
            assertWholeMessage(quest, message, lines)
        }
    }

    private fun assertWholeMessage(title: String, message: String, atMost: Int) {
        val quests = QuestService(publish = { events.publish(it) })
        quests.define(QuestSet(listOf(QuestDefinition("q", title, message))))
        val settings = AchievementToastSettings(holdSeconds = 9f, slideSeconds = 1f)
        val system = QuestUiSystem(events, quests, settings = settings)
        system.init(Scene("Level"))
        quests.start("q")
        val drawn = mutableListOf<Drawn>()
        val font = recordingFont(drawn)
        val strings = mockk<StringManager>().also { every { it.getString(any()) } answers { firstArg() } }
        val size = UiScreenSize(1280, 720)
        val layout = UiLayoutSystem(screen = { size })
        val renderer = UiRenderSystem({ null }, strings, { font }, { null })
        repeat(2) {
            drawn.clear()
            system.update(1f)
            layout.layoutCanvas(system.overlay, size)
            renderer.draw(UiDrawList(), listOf(system.overlay))
        }

        val panel = system.overlay.children.first()
        fun linesOf(name: String): List<Drawn> {
            val part = panel.children.first { it.name == name }
            val scale = system.overlay.requireComponent<UICanvasComponent>().scale
            val rect = part.requireComponent<UIElementComponent>().rect
            val fontSize = part.requireComponent<UITextComponent>().fontSize * scale
            return drawn.filter { it.size == fontSize && it.text != QuestUiSystem.STARTED_KEY }
                .onEach { assertTrue(it.y >= rect.y * scale - 1f, "$it is cut at the top") }
                .onEach {
                    assertTrue(it.right <= rect.right * scale + 1f, "$it is cut at the right")
                    assertTrue(it.y + it.size <= rect.bottom * scale + 1f, "$it is cut at the bottom")
                }
        }
        val messageLines = linesOf("Description")
        assertEquals(message, messageLines.joinToString(" ") { it.text })
        assertTrue(messageLines.size <= atMost)
        assertEquals(title, linesOf("Title").joinToString(" ") { it.text })
        val tops = drawn.map { it.y }
        assertEquals(tops.sorted(), tops, "no line of the title over the message")
        val panelRect = panel.requireComponent<UIElementComponent>().rect
        val description = panel.children.first { it.name == "Description" }.requireComponent<UIElementComponent>().rect
        assertEquals(AchievementToast.HEIGHT - 108f, panelRect.bottom - description.bottom, 0.01f)
        system.destroy()
    }

    private data class Drawn(val text: String, val right: Float, val y: Float, val size: Float)

    private fun recordingFont(drawn: MutableList<Drawn>) = object : UiFont {
        override fun measure(text: String, size: Float) = text.length * size * 0.5f

        override fun draw(
            list: UiDrawList, text: String, x: Float, y: Float, size: Float, r: Float, g: Float, b: Float, a: Float,
        ): Float {
            drawn += Drawn(text, x + measure(text, size), y, size)
            return measure(text, size)
        }
    }

    @Test
    fun WrapTextLines_KeepsBreaksAndSplitsAWordWiderThanTheLine() {
        fun wrap(text: String, width: Float) = wrapTextLines(text, width) { it.length.toFloat() }
        assertEquals("ab cd\nef\n\ngh", wrap("ab cd ef\n\ngh", 5f))
        assertEquals("a\nbcdef\ngh i", wrap("a bcdefgh i", 5f))
        assertEquals("a\nb", wrap("ab", 0f))
    }
}
