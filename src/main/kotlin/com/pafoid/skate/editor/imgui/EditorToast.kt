package com.pafoid.skate.editor.imgui

object EditorToast {
    const val DURATION_MS = 6000L

    private class Entry(val text: String, val at: Long)

    @Volatile
    private var latest: Entry? = null

    fun show(text: String, now: Long = System.currentTimeMillis()) {
        latest = Entry(text, now)
    }

    fun current(now: Long = System.currentTimeMillis()): String? = latest?.takeIf { now - it.at < DURATION_MS }?.text
}
