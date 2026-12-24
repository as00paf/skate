package com.pafoid.skate.editor.data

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

    fun report(focused: Boolean, hovered: Boolean) {
        this.focused = focused
        this.hovered = hovered
    }

    fun consume(): Pair<Boolean, Boolean> = (focused to hovered).also {
        focused = false
        hovered = false
    }
}
