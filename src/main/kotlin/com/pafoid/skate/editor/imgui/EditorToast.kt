package com.pafoid.skate.editor.imgui

object EditorToast {
    const val DURATION_MS = 6000L

    private class Entry(val text: String, val at: Long, val error: Boolean)

    @Volatile
    private var latest: Entry? = null

    val isError: Boolean get() = latest?.error == true

    fun show(text: String, now: Long = System.currentTimeMillis(), error: Boolean = false) {
        latest = Entry(text, now, error)
    }

    fun current(now: Long = System.currentTimeMillis()): String? = latest?.takeIf { now - it.at < DURATION_MS }?.text
}
