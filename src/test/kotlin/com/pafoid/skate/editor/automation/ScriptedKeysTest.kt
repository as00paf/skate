package com.pafoid.skate.editor.automation

import com.pafoid.skate.editor.animation.controllereditor.AnimatorWindowController
import com.pafoid.skate.editor.animation.controllereditor.ResolvedController
import com.pafoid.skate.editor.data.EditorInputMappings
import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.imgui.keyStrings
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.handlers.projectIn
import com.pafoid.skate.editor.ui.windows.animation.AnimatorWindow
import com.pafoid.skate.editor.ui.windows.debug.ConsoleWindow
import com.pafoid.skate.editor.ui.windows.input.KeyBindingsWindow
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.input.listeners.KeyListener
import com.pafoid.skate.testing.orFail
import imgui.ImGui
import imgui.callback.ImStrConsumer
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import org.junit.jupiter.api.io.TempDir
import org.lwjgl.glfw.GLFW
import java.io.File

class ScriptedKeysTest {
    @JvmField
    @RegisterExtension
    val imgui = ImGuiTestHarness.PerTest()

    @TempDir
    lateinit var dir: File

    private val logger = LoggerService()
    private val engine = mockk<Engine>(relaxed = true)
    private val log = mutableListOf<String>()

    @BeforeEach
    fun setup() {
        every { engine.stringManager } returns keyStrings(mutableListOf(), known = false)
        every { engine.eventSystem } returns EventSystem()
        every { engine.logger } returns logger
        UiProbe.active = true
    }

    @AfterEach
    fun teardown() {
        UiProbe.active = false
    }

    private fun play(name: String, script: String, window: () -> Unit) {
        val input = ImGuiUiInput(ScriptableImGuiGlfw { true }, KeyListener(), mockk(relaxed = true), 0L)
        val runner = UiScriptRunner(UiScript.parse(script), { UiProbe.lastFrame }, input) { log += it }
        var frames = 0
        while (runner.state == UiScriptRunner.State.RUNNING && frames++ < MAX_FRAMES) {
            UiProbe.endFrame()
            runner.frame(1f / 60f)
            ImGuiTestHarness.frame {
                ImGui.setNextWindowSize(1200f, 800f)
                UiProbe.scope(name) { window() }
            }
        }
        assertEquals(UiScriptRunner.State.DONE, runner.state, log.toString())
    }

    @Test
    fun CtrlS_InTheAnimator_SavesAndPasses() {
        val file = File(dir, "c.controller.json")
        file.writeText(AnimationControllerAsset("c", "idle", listOf(StateDef("idle", ""))).toJson())
        val before = file.readText()
        val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
        val controller = AnimatorWindowController(
            execute = { undo.executeCommand(it) },
            resolve = { p -> File(p).takeIf { it.isFile }?.let { ResolvedController(p, it, it.readText()) } },
        )
        val window = AnimatorWindow(engine, mockk(relaxed = true), projectIn(dir), controller)
        window.isOpen.set(true)
        assertTrue(controller.open(file.absolutePath))
        val script = """
            {"op":"click","path":"window.animator/btn.animator_window.add_state"}
            {"op":"key","keys":"ctrl+s"}
        """
        play("window.animator", script) { window.imgui() }
        assertNotEquals(before, file.readText())
        assertFalse(controller.document.orFail().dirty)
    }

    @Test
    fun AKeyNoWindowReads_StillFails() {
        val script = UiScript.parse("""{"op":"key","keys":"j"}""")
        val input = ImGuiUiInput(ScriptableImGuiGlfw { true }, KeyListener(), mockk(relaxed = true), 0L)
        val runner = UiScriptRunner(script, { emptyList() }, input) { log += it }
        repeat(MAX_FRAMES) {
            runner.frame(1f / 60f)
            ImGuiTestHarness.frame { }
        }
        assertEquals(UiScriptRunner.State.FAILED, runner.state)
    }

    @Test
    fun AKeyForMeasure_IsTakenByKeyBindings() {
        val settings = mockk<EditorSettingsManager>(relaxed = true)
        val mappings = EditorInputMappings()
        every { settings.editorSettings.editorInputMappings } returns mappings
        val window = KeyBindingsWindow(engine, settings, engine.stringManager, mockk(relaxed = true))
        window.keyBindingTab = KeyBindingsWindow.TAB_EDITOR
        window.open()
        val row = "window.keybindings/${EditorShortcuts.MEASURE.labelKey}/lbl.keybindings.rebind.tooltip"
        val script = """
            {"op":"wait","frames":5}
            {"op":"click","path":"$row"}
            {"op":"key","keys":"j"}
        """
        play("window.keybindings", script) { window.imgui() }
        assertEquals(GLFW.GLFW_KEY_J, mappings.measureTool.keyboardKey)
    }

    @Test
    fun CtrlC_InTheConsole_CopiesAndPasses() {
        var clipboard = ""
        ImGui.getIO().setSetClipboardTextFn(object : ImStrConsumer() {
            override fun accept(text: String) {
                clipboard = text
            }
        })
        val window = ConsoleWindow(engine)
        listOf("first", "second").forEach { logger.log(it, source = "engine") }
        val script = """
            {"op":"click","path":"window.console/row.1"}
            {"op":"key","keys":"ctrl+c"}
        """
        play("window.console", script) { window.imgui() }
        assertTrue(clipboard.trim().endsWith("second"), clipboard)
    }

    private companion object {
        const val MAX_FRAMES = 600
    }
}
