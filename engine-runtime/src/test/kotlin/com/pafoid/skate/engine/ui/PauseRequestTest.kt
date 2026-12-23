package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.getComponent
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Each request to pause reaches the game, whether or not its scene has the stock pause menu. */
class PauseRequestTest {

    private val engine = Engine().also { it.runtimePlaying = true }
    private val pause = engine.createPauseMenu(defer = { it() })
    private val heard = mutableListOf<PauseSource>()

    private fun load(scene: Scene) {
        engine.eventSystem.subscribe<PauseRequested> { heard += it.source }
        engine.systemManager.addSystem(pause)
        engine.systemManager.start()
        engine.systemManager.loadScene(scene)
        engine.systemManager.update(1f / 60f)
    }

    @AfterEach
    fun cleanup() = engine.destroy()

    @Test
    fun withoutAPauseMenu_TheRequestIsPublished_AndNothingFreezes() {
        load(Scene("Racing").also { it.isRunning = true })
        engine.requestPause(PauseSource.KEY)
        engine.requestPause(PauseSource.BACKGROUND)

        assertEquals(listOf(PauseSource.KEY, PauseSource.BACKGROUND), heard)
        assertFalse(pause.isOpen)
        assertFalse(engine.paused)
    }

    @Test
    fun withAPauseMenu_TheRequestIsPublished_ThenTheMenuOpens() {
        load(playingLevel())
        engine.requestPause(PauseSource.BACK)

        assertEquals(listOf(PauseSource.BACK), heard)
        assertTrue(pause.isOpen)
        assertTrue(engine.paused)
    }

    @Test
    fun aMenuThatDoesNotOpenOnPause_StaysClosed_AndTheRequestIsStillPublished() {
        val level = playingLevel()
        requireNotNull(level.children.single().getComponent<PauseMenuComponent>()).opensOnPause = false
        load(level)

        engine.requestPause(PauseSource.KEY)

        assertEquals(listOf(PauseSource.KEY), heard)
        assertFalse(pause.isOpen)
        assertFalse(engine.paused)
    }

    @Test
    fun outsidePlay_NothingIsPublished() {
        load(playingLevel())
        engine.runtimePlaying = false
        engine.requestPause(PauseSource.KEY)

        assertTrue(heard.isEmpty())
        assertFalse(pause.isOpen)
    }
}
