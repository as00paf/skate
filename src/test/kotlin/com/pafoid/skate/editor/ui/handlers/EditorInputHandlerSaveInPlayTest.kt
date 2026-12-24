package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.data.EditorFocus
import com.pafoid.skate.editor.data.EditorInputMappings
import com.pafoid.skate.editor.data.EditorInputState
import com.pafoid.skate.editor.data.ViewportFocusReport
import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.imgui.keyStrings
import com.pafoid.skate.editor.settings.EditorSettings
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.SceneControls
import com.pafoid.skate.editor.ui.windows.assets.FileInspectorRows
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.input.InputProvider
import imgui.ImGui
import imgui.flag.ImGuiKey
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW

class EditorInputHandlerSaveInPlayTest {
    private val focus = ViewportFocusReport()
    private var playing = true
    private var paused = false
    private var refusals = 0

    private val handler: EditorInputHandler = run {
        val input = mockk<InputProvider>(relaxed = true)
        val engine = mockk<Engine>()
        val settingsManager = mockk<EditorSettingsManager>()
        every { engine.logger } returns mockk(relaxed = true)
        every { engine.inputProvider } returns input
        every { engine.runtimePlaying } answers { playing }
        every { engine.paused } answers { paused }
        every { engine.sceneManager.currentScene } returns mockk<Scene>()
        every { settingsManager.editorSettings } returns EditorSettings(editorInputMappings = EditorInputMappings())
        every { input.isControlKeyDown() } returns true
        every { input.keyBeginPress(any()) } answers { firstArg<Int>() == GLFW.GLFW_KEY_S }
        EditorViews.scenes = object : SceneControls by SceneControls.None {
            override fun save(scene: Scene) {
                refusals++
            }
        }
        EditorInputHandler(EditorInputState(), engine, settingsManager, focus)
    }

    @AfterEach
    fun tearDown() {
        EditorViews.reset()
        repeat(2) { EditorFocus.endFrame() }
    }

    @Test
    fun SaveKeyInPlay_AGameUsingCtrlAndSIsToldOncePerPlay() {
        focus.report(focused = true, hovered = true)
        repeat(3) { handler.updateAlways() }
        assertEquals(1, refusals)

        playing = false
        handler.updateAlways()
        assertEquals(1, refusals)
        playing = true
        handler.updateAlways()
        assertEquals(2, refusals)
    }

    @Test
    fun SaveKeyInPlay_AnswersEveryTimeWhenTheGameDoesNotHaveTheKeys() {
        repeat(2) { handler.updateAlways() }
        assertEquals(2, refusals)

        focus.report(focused = true, hovered = true)
        paused = true
        repeat(2) { handler.updateAlways() }
        assertEquals(4, refusals)
    }

    @Test
    fun SaveKeyInPlay_SavesTheFileBeingEditedInstead() = ImGuiTestHarness.use {
        var saves = 0
        var dirty = true
        fun frame() {
            ImGuiTestHarness.windowFrame("Material") {
                FileInspectorRows.revertApply(keyStrings(mutableSetOf()), "btn.config", dirty, revert = {}) {
                    saves++
                    dirty = false
                }
            }
            EditorFocus.endFrame()
        }
        repeat(2) { frame() }
        handler.updateAlways()
        listOf(ImGuiKey.ModCtrl, ImGuiKey.S).forEach { ImGui.getIO().addKeyEvent(it, true) }
        repeat(3) { frame() }

        assertEquals(1, saves)
        assertEquals(0, refusals)
        handler.updateAlways()
        assertEquals(1, refusals, "with nothing left to save there, the key is the scene's again")
    }
}
