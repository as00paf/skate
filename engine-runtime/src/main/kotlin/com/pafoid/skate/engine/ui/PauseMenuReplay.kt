package com.pafoid.skate.engine.ui

/** The screen the pause menu's Replay row opens. */
interface PauseMenuReplay {
    /** False hides the row: the scene records no replay. Read when the menu opens. */
    val isAvailable: Boolean

    val isOpen: Boolean

    fun open()

    /** One step back; from the screen's first page, back to the pause menu. */
    fun back()
}

/**
 * Whether the pause menu or its Replay screen shows, for a host's back button and app switches. Setting it to true
 * opens the pause menu when neither shows and the scene's menu opens on a pause request; false goes one step back.
 */
var PauseMenuSystem.isShowing: Boolean
    get() = isOpen || replay?.isOpen == true
    set(show) {
        val screen = replay?.takeIf { it.isOpen }
        when {
            show -> openOnPause()
            screen != null -> screen.back()
            else -> close()
        }
    }
