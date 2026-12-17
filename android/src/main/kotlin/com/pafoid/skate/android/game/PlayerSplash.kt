package com.pafoid.skate.android.game

import com.pafoid.skate.engine.project.Project

/**
 * The project's splash at startup, as the desktop's `GameStartup.runWithSplash`: it starts before the game
 * loop, so it covers the first frames. The packed project carries the export's splash, a pack path or an `engine:`
 * reference, blank for none. [showSplash] is `Renderer.showSplash`; it draws into the scene frame buffer the player
 * presents.
 */
internal object PlayerSplash {
    fun runWithSplash(project: Project, showSplash: (path: String, seconds: Float) -> Boolean, run: () -> Unit) {
        showSplash(project.splashPath, project.splashSeconds)
        run()
    }
}
