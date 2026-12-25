package com.pafoid.skate.editor.imgui

import com.pafoid.skate.engine.input.InputProvider

internal object ImGuiCaptureHooks {
    fun install(input: InputProvider, keyboard: () -> Boolean, mouse: () -> Boolean, viewCovered: () -> Boolean) {
        input.keyListener.captureKeyboard = keyboard
        input.mouseListener.captureMouse = mouse
        input.mouseListener.viewCovered = viewCovered
    }

    fun reset(input: InputProvider) {
        input.keyListener.captureKeyboard = { false }
        input.mouseListener.captureMouse = { false }
        input.mouseListener.viewCovered = { false }
    }
}
