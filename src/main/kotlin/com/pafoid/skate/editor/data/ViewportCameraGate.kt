package com.pafoid.skate.editor.data

object ViewportCameraGate {
    /** WASD / up-down fly: the viewport is focused, no text field takes keys and Ctrl is up (Ctrl+S, Ctrl+D...). */
    fun flyAllowed(viewportFocused: Boolean, textInputActive: Boolean, ctrlDown: Boolean): Boolean =
        viewportFocused && !textInputActive && !ctrlDown

    /** Mouse look / orbit (middle drag): the viewport is focused and the pointer is over its image. */
    fun lookAllowed(viewportFocused: Boolean, pointerInsideImage: Boolean): Boolean =
        viewportFocused && pointerInsideImage

    /** Wheel zoom: the pointer is over the viewport image and the viewport window is the hovered one. */
    fun zoomAllowed(viewportHovered: Boolean, pointerInsideImage: Boolean): Boolean =
        viewportHovered && pointerInsideImage

    /**
     * The maximize shortcut (Shift+Space by default): not while a text field takes keys (the Script Editor types a
     * space) and not while the viewport is focused (Shift and Space fly the camera).
     */
    fun maximizeShortcutAllowed(viewportFocused: Boolean, textInputActive: Boolean): Boolean =
        !viewportFocused && !textInputActive
}

class ViewportFocusReport {
    private var focused = false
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
