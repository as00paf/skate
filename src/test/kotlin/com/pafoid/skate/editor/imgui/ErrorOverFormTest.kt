package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.automation.UiNode
import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.systems.CloseGuard
import com.pafoid.skate.editor.systems.CloseTarget
import com.pafoid.skate.editor.systems.UnsavedAsset
import com.pafoid.skate.editor.systems.UnsavedAssetRegistry
import com.pafoid.skate.editor.systems.UnsavedKind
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
    private val unsaved = UnsavedAssetRegistry().also {
        it.register { listOf(UnsavedAsset(UnsavedKind.SCENE, "Main.scene", "Main", save = {})) }
    }
    private val guard = CloseGuard(unsaved)
    private val question = UnsavedAssetsModal(keyStrings(mutableListOf()), guard, CloseGuard(UnsavedAssetRegistry()))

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
            question.render()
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

    @Test
    fun UnsavedChanges_AreAskedAboutOverTheForm_AndCancelLeadsBackToIt() {
        wizard.isOpen.set(true)
        repeat(3) { shown() }

        guard.request(CloseTarget.PROJECT) {}
        repeat(3) { shown() }
        repeat(4) { assertEquals(listOf(QUESTION), shown()) }

        guard.cancel()
        repeat(3) { shown() }
        repeat(4) { assertEquals(listOf(FORM), shown()) }
    }

    private companion object {
        const val QUESTION = "dialog.unsaved_assets.title"
        const val FORM = "wizard.project.title"
        const val ERROR = "error.create_project.title"
    }
}
