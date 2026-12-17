package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A headless run's Restart restores the current scene, as the exported game's Restart does. */
class PlaySceneRestartTest {
    private val engine = Engine(referenceOnlyAssets = true).apply {
        logger.consoleSink = { _, _ -> }
        startHeadless()
    }

    @AfterEach
    fun cleanup() = engine.destroy()

    private fun scene(name: String): Scene = Scene(name).apply { addChild(GameObject("Box").addComponent(Transform())) }

    private fun Scene.boxX(): Float = children.first { it.name == "Box" }.getComponent<Transform>()!!.translation.x

    private fun Scene.moveBox(x: Float) {
        children.first { it.name == "Box" }.getComponent<Transform>()!!.translation.x = x
    }

    private fun restart(): PlaySceneRestart =
        PlaySceneRestart(engine.sceneManager, engine.serializer, engine.eventSystem)

    @Test
    fun Restart_RestoresTheCurrentScene_AsItWasWhenItBecameCurrent_EveryTime() {
        val level = scene("Level")
        engine.sceneManager.openScene(level)
        restart().use { restart ->
            level.moveBox(4f)
            assertTrue(restart.restart())
            val fresh = engine.sceneManager.currentScene!!
            assertNotSame(level, fresh)
            assertEquals(0f, fresh.boxX())

            fresh.moveBox(7f)
            assertTrue(restart.restart())
            assertEquals(0f, engine.sceneManager.currentScene!!.boxX(), "a second restart goes back to the same point")
        }
    }

    @Test
    fun Restart_AfterAScriptSwitchedScenes_RestoresThatScene_AsItWasWhenItBecameCurrent() {
        val menu = scene("Menu")
        engine.sceneManager.openScene(menu)
        restart().use { restart ->
            val level = scene("Level").apply { moveBox(2f) }
            engine.sceneManager.openScene(level)
            level.moveBox(9f)

            assertTrue(restart.restart())
            val fresh = engine.sceneManager.currentScene!!
            assertEquals("Level", fresh.name, "the current scene, not the run's first one")
            assertEquals(2f, fresh.boxX())
        }
    }

    @Test
    fun Restart_WithNoSceneOpen_IsFalse() {
        restart().use { assertFalse(it.restart()) }
    }

    @Test
    fun EnginePlayWorld_InstallsTheRestartForTheRunOnly_AndReportsTheSceneTheRunEndedOn() {
        val level = scene("Level")
        engine.sceneManager.openScene(level)
        val before = engine.pauseActions.restart
        val world = EnginePlayWorld(engine, level)
        world.settle()
        world.start()
        level.moveBox(3f)
        engine.pauseActions.restart()
        assertEquals(0f, engine.sceneManager.currentScene!!.boxX(), "the pause menu's Restart restored the scene")
        assertTrue(engine.logger.logs.any { "Restarted scene Level" in it.message })
        world.stop()

        assertSame(engine.sceneManager.currentScene, world.copy, "the run reports the restored scene")
        assertFalse(world.copy.isRunning)
        assertSame(before, engine.pauseActions.restart, "the engine's own Restart is back after the run")
    }
}
