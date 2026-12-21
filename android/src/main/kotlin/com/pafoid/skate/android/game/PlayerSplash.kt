package com.pafoid.skate.android.game

import com.pafoid.skate.engine.project.Project

internal object PlayerSplash {
    fun runWithSplash(project: Project, showSplash: (path: String, seconds: Float) -> Boolean, run: () -> Unit) {
        showSplash(project.splashPath, project.splashSeconds)
        run()
    }
}
