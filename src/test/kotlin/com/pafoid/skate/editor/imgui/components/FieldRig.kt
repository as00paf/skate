package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import imgui.ImGui
import imgui.flag.ImGuiKey
import io.mockk.every
import io.mockk.mockk

internal class FieldRig(component: Component, private val draw: (Engine) -> Unit) : AutoCloseable {
    private val quiet = LoggerService().apply { consoleSink = { _, _ -> } }
    private val strings = StringManager(quiet, "en").apply { check(loadStrings(Assets.Strings.EDITOR_STRINGS)) }
    private val events = EventSystem()
    private val scene = Scene("main")
    val engine: Engine = mockk(relaxed = true) {
        every { stringManager } returns strings
        every { eventSystem } returns events
        every { logger } returns quiet
        every { sceneManager.currentScene } returns scene
    }

    init {
        ImGuiTestHarness.open(themes = false)
        MImGui.strings = strings
        EditorViews.session = EditorSession(engine, mockk(relaxed = true), UndoRedoManager(events, quiet))
        scene.addChild(GameObject("Edited").addComponent(component))
        frames(2)
    }

    fun frames(count: Int = 1) = repeat(count) {
        ImGuiTestHarness.windowFrame("Fields", 20f, 20f, width = 700f, height = 700f) { draw(engine) }
    }

    fun clickAt(x: Float, y: Float) {
        val io = ImGui.getIO()
        io.addMousePosEvent(x, y)
        frames()
        io.addMouseButtonEvent(0, true)
        frames()
        io.addMouseButtonEvent(0, false)
        frames()
    }

    fun clickElsewhere() = clickAt(1200f, 900f)

    fun key(key: Int) {
        ImGui.getIO().addKeyEvent(key, true)
        frames()
        ImGui.getIO().addKeyEvent(key, false)
        frames()
    }

    fun type(text: String) {
        ImGui.getIO().addInputCharactersUTF8(text)
        frames(2)
    }

    fun openNumber(x: Float, y: Float) {
        val io = ImGui.getIO()
        io.addKeyEvent(ImGuiKey.ModCtrl, true)
        frames()
        clickAt(x, y)
        io.addKeyEvent(ImGuiKey.ModCtrl, false)
        frames()
    }

    override fun close() {
        EditorViews.reset()
        MImGui.strings = null
        ImGuiTestHarness.close()
    }
}
