package com.pafoid.skate.editor.automation

import com.pafoid.skate.engine.input.listeners.KeyListener
import imgui.ImGui
import imgui.flag.ImGuiKey
import imgui.glfw.ImGuiImplGlfw
import org.lwjgl.glfw.GLFW

/**
 * ImGui's GLFW backend that ignores the real mouse and keyboard while a UI script runs ([scripted]), so a person
 * moving the mouse over the window can't break the script. Without a script it is the stock backend.
 */
class ScriptableImGuiGlfw(private val scripted: () -> Boolean) : ImGuiImplGlfw() {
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

/** [UiInput] into ImGui's event queue; keys also reach the engine's [keys] (editor shortcuts) of [window]. */
class ImGuiUiInput(
    private val backend: ScriptableImGuiGlfw,
    private val keys: KeyListener,
    private val window: Long,
) : UiInput {
    override fun mouseMove(x: Float, y: Float) = ImGui.getIO().addMousePosEvent(x, y)

    override fun mouseButton(button: Int, down: Boolean) = ImGui.getIO().addMouseButtonEvent(button, down)

    override fun key(key: Int, down: Boolean, mods: Int) {
        val io = ImGui.getIO()
        MOD_KEYS[key]?.let { io.addKeyEvent(it, down) }
        io.addKeyEvent(backend.imGuiKey(key), down)
        keys.keyCallback(window, key, 0, if (down) GLFW.GLFW_PRESS else GLFW.GLFW_RELEASE, mods)
    }

    override fun text(text: String) = ImGui.getIO().addInputCharactersUTF8(text)

    override fun watchKeys() = UiKeyTrace.reset()

    override fun keysConsumed(): Boolean = UiKeyTrace.consumed || ImGui.getIO().wantCaptureKeyboard

    // A window's ImGui ID is the hash of its `###` part alone, so the key finds it whatever its translated title.
    override fun focusWindow(key: String) = ImGui.setWindowFocus("###$key")

    private companion object {
        val MOD_KEYS = mapOf(
            GLFW.GLFW_KEY_LEFT_CONTROL to ImGuiKey.ModCtrl,
            GLFW.GLFW_KEY_LEFT_SHIFT to ImGuiKey.ModShift,
            GLFW.GLFW_KEY_LEFT_ALT to ImGuiKey.ModAlt,
        )
    }
}
