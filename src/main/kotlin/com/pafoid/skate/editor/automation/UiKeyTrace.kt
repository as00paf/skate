package com.pafoid.skate.editor.automation

/** Whether an editor shortcut fired since the last [reset]; a UI script's key step fails when nothing took its key. */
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
