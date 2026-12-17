package com.pafoid.skate.android.game

import com.pafoid.skate.engine.project.Project
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerSplashTest {
    private fun project(path: String, seconds: Float) =
        Project(name = "p", projectPath = "p", defaultScene = "", scenesPath = emptyList()).apply {
            splashPath = path
            splashSeconds = seconds
        }

    @Test
    fun theProjectsSplashStartsBeforeTheGameLoop() {
        val calls = mutableListOf<String>()
        val showSplash = { path: String, seconds: Float ->
            calls += "splash $path $seconds"
            true
        }
        PlayerSplash.runWithSplash(project("Textures/splash.png", 3f), showSplash) {
            calls += "loop"
        }
        assertEquals(listOf("splash Textures/splash.png 3.0", "loop"), calls)
    }

    @Test
    fun withoutASplash_theGameLoopStillRuns() {
        val calls = mutableListOf<String>()
        PlayerSplash.runWithSplash(project("", 0f), { path, seconds -> calls += "splash '$path' $seconds"; false }) {
            calls += "loop"
        }
        assertEquals(listOf("splash '' 0.0", "loop"), calls)
    }
}
