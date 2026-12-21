package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.gameplay.achievements.AchievementDefinition
import com.pafoid.skate.engine.gameplay.achievements.AchievementService
import com.pafoid.skate.engine.gameplay.achievements.AchievementSet
import com.pafoid.skate.engine.getComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AchievementToastTest {
    private val settings = AchievementToastSettings(holdSeconds = 2f, slideSeconds = 1f)
    private fun def(id: String, hidden: Boolean = false, goal: Int = 1) =
        AchievementDefinition(id, "$id.title", "$id.desc", hidden = hidden, goal = goal)

    @Test
    fun AchievementToastQueue_ShowsOneAtATimeInOrder() {
        val queue = AchievementToastQueue(settings)
        queue.enqueue(def("a"))
        queue.enqueue(def("b"))
        assertEquals("a", queue.current?.id)
        assertEquals(1, queue.pending)
        queue.update(0.5f)
        assertEquals(0.5f, queue.slide, 1e-4f)
        queue.update(1.5f)
        assertEquals(1f, queue.slide, 1e-4f)
        queue.update(1.5f)
        assertEquals(0.5f, queue.slide, 1e-4f)
        assertEquals("a", queue.current?.id)
        queue.update(0.5f)
        assertEquals("b", queue.current?.id)
        assertEquals(0f, queue.slide, 1e-4f)
        queue.update(4f)
        assertNull(queue.current)
    }

    @Test
    fun AchievementToastSystem_ShowsAToastPerUnlockAndHidesWhenDone() {
        val events = EventSystem()
        val service = AchievementService(publish = { events.publish(it) })
        service.define(AchievementSet(listOf(def("a"), def("b"))))
        val system = AchievementToastSystem(events, service, settings)
        val scene = Scene("Level")
        system.init(scene)
        service.unlock("a")
        service.unlock("b")
        system.update(0.1f)
        val canvas = requireNotNull(system.overlay.getComponent<UICanvasComponent>())
        assertTrue(canvas.visible)
        val panel = system.overlay.children.first()
        val title = requireNotNull(panel.children.first { it.name == "Title" }.getComponent<UITextComponent>())
        assertEquals("a.title", title.key)
        system.update(4f)
        assertEquals("b.title", title.key)
        system.update(10f)
        assertFalse(canvas.visible)
        system.destroy()
    }

    @Test
    fun AchievementListWidget_ShowsUnlockedProgressAndHiddenRows() {
        val service = AchievementService()
        service.define(AchievementSet(listOf(def("a"), def("b", goal = 3), def("c", hidden = true))))
        service.unlock("a")
        service.report("b")
        val rows = AchievementListWidget.rows(service)
        assertEquals(
            listOf(
                AchievementListWidget.UNLOCKED_KEY,
                AchievementListWidget.PROGRESS_KEY,
                AchievementListWidget.HIDDEN_KEY,
            ),
            rows.map { it.key },
        )
        assertEquals(listOf("@b.title", "@b.desc", "1", "3"), rows[1].args)
    }

    @Test
    fun ToastOverlay_FillsOncePerToastPlacesEachFrameAndLeavesTheSceneOnDetach() {
        val filled = mutableListOf<String>()
        var placed = 0
        val toast = ToastOverlay(settings, name = "Toast", fill = { filled += it.id }, place = { _, _ -> placed++ })
        val scene = Scene("Level")
        toast.update(scene, 0.1f)
        assertNull(toast.overlay.parent)
        toast.queue.enqueue(def("a"))
        toast.update(scene, 0.1f)
        toast.update(scene, 0.1f)
        assertEquals("Toast", toast.overlay.name)
        assertTrue(toast.overlay.parent === scene)
        assertTrue(toast.overlay.getComponent<UICanvasComponent>()?.visible == true)
        assertEquals(listOf("a"), filled)
        assertEquals(2, placed)
        toast.detach()
        assertNull(toast.overlay.parent)
        assertNull(toast.queue.current)
    }
}
