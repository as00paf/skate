package com.pafoid.skate.editor.imgui

/**
 * F12's full-screen Game Viewport. View state, like maximize: it changes no project data, so it is never a
 * command and never an Undo entry.
 */
class ViewportFullScreen {
    var on: Boolean = false

    fun toggle() {
        on = !on
    }
}
