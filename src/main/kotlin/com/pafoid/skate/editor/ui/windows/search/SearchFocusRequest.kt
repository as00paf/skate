package com.pafoid.skate.editor.ui.windows.search

/** Focus is requested once when the window opens (or after the clear button). */
class SearchFocusRequest {
    private var isShown = false
    private var pending = false

    /** Call at the start of every frame the window is drawn. Returns `true` on the first frame after it opened. */
    fun beginFrame(): Boolean {
        if (isShown) return false
        isShown = true
        pending = true
        return true
    }

    fun onClosed() {
        isShown = false
        pending = false
    }

    fun request() {
        pending = true
    }

    fun consume(): Boolean {
        val result = pending
        pending = false
        return result
    }
}
