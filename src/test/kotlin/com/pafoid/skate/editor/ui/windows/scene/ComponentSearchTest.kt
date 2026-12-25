package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.editor.automation.UiItem
import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class ComponentSearchTest {
    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(1280f, 1000f, themes = false)

    private val quiet = LoggerService().apply { consoleSink = { _, _ -> } }
    private val strings = StringManager(quiet, "en").apply { check(loadStrings(Assets.Strings.EDITOR_STRINGS)) }
    private val cube = GameObject("Cube").addComponent(Transform()).addComponent(RenderComponent())
    private val scene = Scene("main").apply {
        addChild(cube)
        selectedGameObject = cube
    }
    private val events = EventSystem()
    private val engine = mockk<Engine>(relaxed = true) {
        every { stringManager } returns strings
        every { eventSystem } returns events
        every { logger } returns quiet
        every { sceneManager.currentScene } returns scene
    }

    @AfterEach
    fun teardown() {
        UiProbe.active = false
        MImGui.strings = null
    }

    private fun search(text: String): List<UiItem> {
        MImGui.strings = strings
        UiProbe.active = true
        val window = PropertiesWindow(engine)
        window.searchString.set(text)
        repeat(2) {
            ImGuiTestHarness.frame { window.imgui() }
            UiProbe.endFrame()
        }
        return UiProbe.lastFrame
    }

    private fun sections(text: String): List<String> {
        val types = listOf("Transform", "RenderComponent")
        return search(text).flatMap { it.node.keys }.filter { it in types }
    }

    @Test
    fun Search_FindsTheShownName_AndTheClassName() {
        assertEquals(listOf("RenderComponent"), sections("mesh"))
        assertEquals(listOf("RenderComponent"), sections(" rendercomp "))
        assertEquals(listOf("Transform", "RenderComponent"), sections(""))
    }

    @Test
    fun Search_WithoutAMatch_SaysSo() {
        val none = search("100%s").single { it.node.matchesKey("properties.search.none") }
        assertTrue("\"100%s\"" in none.node.text, none.node.text)
        assertTrue(search("mesh").none { it.node.matchesKey("properties.search.none") })
    }
}
