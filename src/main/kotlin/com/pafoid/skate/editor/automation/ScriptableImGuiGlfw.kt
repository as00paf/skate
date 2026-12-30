package com.pafoid.skate.editor.automation

import com.pafoid.skate.engine.input.listeners.KeyListener
import com.pafoid.skate.engine.input.listeners.MouseListener
import com.pafoid.skate.engine.render.capture.RunCapture
import imgui.ImGui
import imgui.flag.ImGuiKey
import imgui.glfw.ImGuiImplGlfw
import org.lwjgl.glfw.GLFW

class ScriptableImGuiGlfw(
    private val onFocused: () -> Unit = {},
    private val scripted: () -> Boolean,
) : ImGuiImplGlfw() {
    override fun windowFocusCallback(windowId: Long, focused: Boolean) {
        super.windowFocusCallback(windowId, focused)
        if (focused) onFocused()
    }

    override fun mouseButtonCallback(windowId: Long, button: Int, action: Int, mods: Int) {
        if (!scripted()) super.mouseButtonCallback(windowId, button, action, mods)
    }

    override fun cursorPosCallback(windowId: Long, x: Double, y: Double) {
        if (!scripted()) super.cursorPosCallback(windowId, x, y)
    }

    override fun keyCallback(windowId: Long, key: Int, scancode: Int, action: Int, mods: Int) {
        if (!scripted()) super.keyCallback(windowId, key, scancode, action, mods)
    }

    override fun charCallback(windowId: Long, c: Int) {
        if (!scripted()) super.charCallback(windowId, c)
    }

    override fun updateMouseData() {
        if (!scripted()) super.updateMouseData()
    }

    fun imGuiKey(glfwKey: Int): Int = glfwKeyToImGuiKey(glfwKey)
}

class ImGuiUiInput(
    private val backend: ScriptableImGuiGlfw,
    private val keys: KeyListener,
    private val mouse: MouseListener,
    private val window: Long,
) : UiInput {
    override fun mouseMove(x: Float, y: Float) {
        ImGui.getIO().addMousePosEvent(x, y)
        mouse.mousePosCallback(window, x.toDouble(), y.toDouble())
    }

    override fun mouseButton(button: Int, down: Boolean) {
        ImGui.getIO().addMouseButtonEvent(button, down)
        mouse.mouseButtonCallback(window, button, if (down) GLFW.GLFW_PRESS else GLFW.GLFW_RELEASE, 0)
    }

    override fun key(key: Int, down: Boolean, mods: Int) {
        val io = ImGui.getIO()
        MOD_KEYS[key]?.let { io.addKeyEvent(it, down) }
        val imGuiKey = backend.imGuiKey(key)
        io.addKeyEvent(imGuiKey, down)
        io.setKeyEventNativeData(imGuiKey, key, 0)
        keys.keyCallback(window, key, 0, if (down) GLFW.GLFW_PRESS else GLFW.GLFW_RELEASE, mods)
    }

    override fun text(text: String) = ImGui.getIO().addInputCharactersUTF8(text)

    override fun watchKeys() = UiKeyTrace.reset()

    override fun keysConsumed(): Boolean = UiKeyTrace.consumed || ImGui.getIO().wantCaptureKeyboard

    override fun textFocused(): Boolean = ImGui.getIO().wantTextInput

    override fun appOrigin(): UiStep.Point = ImGui.getMainViewport().let { UiStep.Point(it.posX, it.posY) }

    override fun shot(name: String): Boolean = RunCapture.shoot(name)

    override fun focusWindow(key: String) = ImGui.setWindowFocus("###$key")

    private companion object {
        val MOD_KEYS = mapOf(
            GLFW.GLFW_KEY_LEFT_CONTROL to ImGuiKey.ModCtrl,
            GLFW.GLFW_KEY_LEFT_SHIFT to ImGuiKey.ModShift,
            GLFW.GLFW_KEY_LEFT_ALT to ImGuiKey.ModAlt,
        )
    }
}
