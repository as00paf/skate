package com.pafoid.skate.editor.ui.windows.search

class SearchFocusRequest {
    private var isShown = false
    private var pending = false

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
