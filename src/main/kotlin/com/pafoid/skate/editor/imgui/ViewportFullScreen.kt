package com.pafoid.skate.editor.imgui

class ViewportFullScreen(
    private val windowsInFront: () -> List<String>,
    private val bringBack: (String) -> Unit,
) {
    var on: Boolean = false
    private var covered: List<String>? = null

    fun toggle() {
        on = !on
    }

    fun onWindowShown(name: String) {
        covered = covered?.let { it - name + name }
    }

    fun beforeFrame() {
        val windows = covered
        if (on && windows == null) covered = windowsInFront()
        if (!on && windows != null) {
            covered = null
            windows.forEach(bringBack)
        }
    }
}
