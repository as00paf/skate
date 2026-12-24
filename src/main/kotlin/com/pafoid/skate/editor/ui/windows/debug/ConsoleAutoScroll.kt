package com.pafoid.skate.editor.ui.windows.debug

class ConsoleAutoScroll(enabled: Boolean = true) {
    var enabled: Boolean = enabled
        private set

    private val lastScrollY = HashMap<String, Float>()

    fun setEnabled(value: Boolean) {
        enabled = value
    }

    fun update(region: String, scrollY: Float, scrollMaxY: Float, hold: Boolean = false): Boolean {
        val atBottom = scrollY >= scrollMaxY - BOTTOM_TOLERANCE
        val previous = lastScrollY.put(region, scrollY)
        if (previous != null) {
            if (enabled && scrollY < previous && !atBottom) {
                enabled = false
            } else if (!enabled && scrollY > previous && atBottom) {
                enabled = true
            }
        }
        return enabled && !hold
    }

    companion object {
        const val BOTTOM_TOLERANCE = 1f
    }
}
