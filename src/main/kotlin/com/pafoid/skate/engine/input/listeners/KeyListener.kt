package com.pafoid.skate.engine.input.listeners

import com.pafoid.skate.engine.input.KeyAction
import com.pafoid.skate.engine.input.TextInputBuffer

class KeyListener {
    val text = TextInputBuffer()
    private var keyPressed = BooleanArray(350)
    private var keyBeginPressed = BooleanArray(350)

    /**
     * True while an overlay UI owns the keyboard (the editor installs ImGui's `wantCaptureKeyboard`). The engine must not
     * call ImGui itself: the exported game has no ImGui context, and reading its IO there ends the process (GUI-14).
     */
    var captureKeyboard: () -> Boolean = { false }

    /** A key event from the [com.pafoid.skate.engine.input.InputBackend]: GLFW key code, [KeyAction]. */
    fun keyCallback(window: Long, key: Int, scanCode: Int, action: Int, mods: Int) {
        if(key in keyPressed.indices){
            if(action == KeyAction.PRESS) {
                keyPressed[key] = true
                keyBeginPressed[key] = true
            } else if(action == KeyAction.REPEAT) {
                text.keyRepeated(key)
            } else if(action == KeyAction.RELEASE){
                keyPressed[key] = false
                keyBeginPressed[key] = false
            }
        }
    }

    fun charCallback(window: Long, codePoint: Int) = text.appendCodePoint(codePoint)

    fun endFrame() {
        keyBeginPressed.fill(false)
        text.endFrame()
    }

    fun isKeyPressed(key: Int): Boolean = if (key in keyPressed.indices) keyPressed[key] && !captureKeyboard() else false

    fun keyBeginPress(key: Int): Boolean {
        return if (key in keyBeginPressed.indices) keyBeginPressed[key] && !captureKeyboard() else false
    }
}