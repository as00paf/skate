package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.automation.UiItem
import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.Scene
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StatusBarMessageTest {
    private val log = LoggerService()
    private val engine = mockk<Engine>(relaxed = true) {
        every { logger } returns log
        every { eventSystem } returns EventSystem(log)
        every { stringManager } returns StringManager(log, "en").apply {
            check(loadStrings(Assets.Strings.EDITOR_STRINGS))
        }
        every { sceneManager.currentScene } returns Scene("FeatureShowcase")
    }

    @AfterEach
    fun clearMessage() = EditorToast.show("", now = 0L)

    @Test
    fun LongMessage_EndsBeforeTheSceneName() {
        for (width in listOf(1920f, 1280f)) {
            val (message, scene) = draw(LONG, width)
            assertEquals("Scene: FeatureShowcase", scene.node.text)
            assertTrue(scene.maxX <= width, "the scene name ends inside $width px")
            assertTrue(message.maxX < scene.minX, "$width px: message to ${message.maxX}, scene from ${scene.minX}")
            assertTrue("…" in message.node.text, message.node.text)
        }
    }

    @Test
    fun MessageThatFits_IsWhole_OnOneLine() {
        assertEquals("Skill refused: id taken", draw("Skill refused:\n  id taken", 1280f).first.node.text)
    }

    private fun draw(message: String, width: Float): Pair<UiItem, UiItem> = ImGuiTestHarness.use(width = width) {
        EditorToast.show(message, error = true)
        val bar = EditorStatusBar(engine)
        UiProbe.active = true
        try {
            ImGuiTestHarness.frame { bar.render() }
            UiProbe.endFrame()
            item("status_bar.message") to item("lbl.status_bar.scene")
        } finally {
            UiProbe.active = false
        }
    }

    private fun item(key: String) = UiProbe.lastFrame.single { key in it.node.keys }

    private companion object {
        val LONG = "Skill 'showcase.quickfeet' can't take the id of 'showcase.dash'. ".repeat(6).trim()
    }
}
