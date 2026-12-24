package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.automation.UiNode
import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.ui.windows.project.ProjectWizardWindow
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import imgui.ImGui
import imgui.flag.ImGuiKey
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class ErrorOverFormTest {
    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest()

    private val events = EventSystem()
    private val wizard = ProjectWizardWindow(Engine())
    private val errors = ErrorDialog(events, keyStrings(mutableListOf()))

    @BeforeEach
    fun watch() {
        UiProbe.active = true
    }

    @AfterEach
    fun stopWatching() {
        UiProbe.active = false
    }

    private fun shown(): List<String> {
        ImGuiTestHarness.frame {
            wizard.imgui()
            errors.render()
        }
        UiProbe.endFrame()
        return UiProbe.lastFrame.filter { it.node.matchesKey(UiNode.MODAL) }.flatMap { it.scope.last().keys }
    }

    @Test
    fun AFailedCreateProject_ShowsItsReason_AndLeadsBackToTheForm() {
        wizard.isOpen.set(true)
        repeat(3) { shown() }
        assertEquals(listOf(FORM), shown())
        val name = wizard.wizard.projectName

        events.publish(EditorError(ERROR, "The folder is read-only"))
        repeat(3) { shown() }
        repeat(4) { assertEquals(listOf(ERROR), shown()) }

        ImGui.getIO().addKeyEvent(ImGuiKey.Escape, true)
        repeat(3) { shown() }
        assertNull(errors.queue.current)
        repeat(4) { assertEquals(listOf(FORM), shown()) }
        assertEquals(name, wizard.wizard.projectName)
    }

    private companion object {
        const val FORM = "wizard.project.title"
        const val ERROR = "error.create_project.title"
    }
}
