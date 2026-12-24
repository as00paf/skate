package com.pafoid.skate.editor.automation

object UiKeyTrace {
    @Volatile
    var consumed = false
        private set

    fun reset() {
        consumed = false
    }

    fun shortcutFired() {
        consumed = true
    }
}
