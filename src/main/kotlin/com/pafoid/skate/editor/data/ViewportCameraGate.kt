package com.pafoid.skate.editor.data

import imgui.ImGui
import imgui.flag.ImGuiHoveredFlags

object ViewportCameraGate {
    fun flyAllowed(viewportFocused: Boolean, textInputActive: Boolean, ctrlDown: Boolean): Boolean =
        viewportFocused && !textInputActive && !ctrlDown

    fun lookAllowed(viewportFocused: Boolean, pointerInsideImage: Boolean): Boolean =
        viewportFocused && pointerInsideImage

    fun zoomAllowed(viewportHovered: Boolean, pointerInsideImage: Boolean): Boolean =
        viewportHovered && pointerInsideImage

    fun maximizeShortcutAllowed(viewportFocused: Boolean, textInputActive: Boolean): Boolean =
        !viewportFocused && !textInputActive
}

class ViewportFocusReport {
    var focused = false
        private set
    private var hovered = false

    var pointerOver = false
        private set

    fun beginFrame() {
        pointerOver = false
    }

    fun trackPointer() {
        pointerOver = ImGui.isWindowHovered(POINTER_FLAGS)
    }

    fun report(focused: Boolean, hovered: Boolean) {
        this.focused = focused
        this.hovered = hovered
    }

    fun consume(): Pair<Boolean, Boolean> = (focused to hovered).also {
        focused = false
        hovered = false
    }
}

private const val POINTER_FLAGS = ImGuiHoveredFlags.RootAndChildWindows or ImGuiHoveredFlags.NoPopupHierarchy or
    ImGuiHoveredFlags.AllowWhenBlockedByActiveItem
