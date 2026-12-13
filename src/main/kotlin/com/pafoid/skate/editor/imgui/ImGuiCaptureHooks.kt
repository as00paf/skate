package com.pafoid.skate.editor.imgui

import com.pafoid.skate.engine.input.InputProvider

internal object ImGuiCaptureHooks {
    fun install(input: InputProvider, keyboard: () -> Boolean, mouse: () -> Boolean) {
        input.keyListener.captureKeyboard = keyboard
        input.mouseListener.captureMouse = mouse
    }

    fun reset(input: InputProvider) {
        input.keyListener.captureKeyboard = { false }
        input.mouseListener.captureMouse = { false }
    }
}
