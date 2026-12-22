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
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EnginePlayWorldRestartTest {
    private val engine = Engine(referenceOnlyAssets = true).apply {
        logger.consoleSink = { _, _ -> }
        startHeadless()
    }

    @AfterEach
    fun cleanup() = engine.destroy()

    private fun scene(name: String): Scene = Scene(name).apply { addChild(GameObject("Box").addComponent(Transform())) }

    private fun Scene.boxTransform(): Transform =
        requireNotNull(children.first { it.name == "Box" }.getComponent<Transform>()) { "Box has no Transform" }

    private fun Scene.boxX(): Float = boxTransform().translation.x

    private fun Scene.moveBox(x: Float) {
        boxTransform().translation.x = x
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
        val current = checkNotNull(engine.sceneManager.currentScene) { "no current scene" }
        assertEquals(0f, current.boxX(), "the pause menu's Restart restored the scene")
        assertTrue(engine.logger.logs.any { "Restarted scene Level" in it.message })
        world.stop()

        assertSame(engine.sceneManager.currentScene, world.copy, "the run reports the restored scene")
        assertFalse(world.copy.isRunning)
        assertSame(before, engine.pauseActions.restart, "the engine's own Restart is back after the run")
    }
}
