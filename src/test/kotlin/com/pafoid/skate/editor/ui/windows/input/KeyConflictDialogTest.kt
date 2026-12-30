package com.pafoid.skate.editor.ui.windows.input

import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.imgui.keyStrings
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputContext
import imgui.ImGui
import imgui.flag.ImGuiKey
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import org.lwjgl.glfw.GLFW

class KeyConflictDialogTest {
    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest()

    private val map = ActionMap()

    private fun window(): KeyBindingsWindow {
        val input = mockk<InputSystem>(relaxed = true)
        every { input.actionMap } returns map
        val engine = mockk<Engine>(relaxed = true)
        every { engine.systemManager.systems } returns listOf(input)
        val projects = mockk<ProjectManager>(relaxed = true)
        every { projects.hasProject() } returns true
        every { projects.currentProject } returns null
        every { projects.getProjectDirectory() } returns null
        return KeyBindingsWindow(engine, mockk(relaxed = true), keyStrings(mutableListOf()), projects)
    }

    @Test
    fun EscapeOnAKeyConflict_ClosesOnlyTheConflict_AndKeepsTheKey() {
        val jump = ActionBinding.Key(GLFW.GLFW_KEY_SPACE)
        val grab = ActionBinding.Key(GLFW.GLFW_KEY_E)
        map.define(ActionDefinition("jump", InputContext.GAMEPLAY, "test", defaults = listOf(jump)))
        map.define(ActionDefinition("grab", InputContext.GAMEPLAY, "test", defaults = listOf(grab)))
        val window = window()
        val frame = { ImGuiTestHarness.frame { window.imgui() } }
        val escape = {
            ImGui.getIO().addKeyEvent(ImGuiKey.Escape, true)
            repeat(3) { frame() }
            ImGui.getIO().addKeyEvent(ImGuiKey.Escape, false)
            repeat(3) { frame() }
        }
        window.open()
        repeat(3) { frame() }
        window.actionPanel.submit(map, "jump", 0, grab)
        repeat(3) { frame() }

        escape()
        assertTrue(window.isOpen.get())
        assertEquals(listOf(jump), map.bindings("jump"))

        escape()
        assertFalse(window.isOpen.get(), "the conflict was closed by the first Escape")
    }
}
