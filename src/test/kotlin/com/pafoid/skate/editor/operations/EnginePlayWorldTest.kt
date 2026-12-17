package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.getComponent
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.Executor

/**
 * CLI-23: [EnginePlayWorld.start] creates the scripts before frame 1, also when their compile comes back late on
 * another thread (the render host's engine compiles on its compiler thread), so frame 1 runs them on every run.
 */
class EnginePlayWorldTest {
    @TempDir
    lateinit var dir: File

    private val engine = Engine(referenceOnlyAssets = true).apply {
        logger.consoleSink = { _, _ -> }
        startHeadless()
    }

    @AfterEach
    fun cleanup() = engine.destroy()

    /** Every compile runs [delayMillis] later on its own thread, as a slow compiler thread would. */
    private fun lateCompiles(delayMillis: Long) = Executor { job ->
        Thread {
            Thread.sleep(delayMillis)
            job.run()
        }.apply { isDaemon = true }.start()
    }

    private fun scriptedScene(compiles: Executor): Pair<Scene, Transform> {
        engine.systemManager.getSystem<ScriptingSystem>()?.let { engine.systemManager.removeSystem(it) }
        engine.systemManager.addSystem(ScriptingSystem(engine.logger, engine.eventSystem, compileExecutor = compiles))
        val script = File(dir, "Mover.lua").apply {
            writeText(
                """
                function onCreate(ctx) ctx.entity.transform.position.y = 5 end
                function onUpdate(ctx, dt) ctx.entity.transform.position.x = ctx.entity.transform.position.x + dt end
                """.trimIndent(),
            )
        }
        val scene = Scene("Play")
        val holder = GameObject("Mover").addComponent(Transform()).addComponent(ScriptComponent(script.absolutePath))
        scene.addChild(holder)
        engine.sceneManager.openScene(scene)
        return scene to holder.getComponent<Transform>()!!
    }

    @Test
    fun Start_ALateCompile_CreatesTheScriptBeforeFrameOne_AndFrameOneRunsIt() {
        val (scene, transform) = scriptedScene(lateCompiles(delayMillis = 150))
        val world = EnginePlayWorld(engine, scene)
        world.settle()
        assertFalse(scene.isRunning)

        world.start()
        assertTrue(scene.isRunning, "the copy runs from frame 1")
        assertEquals(5f, transform.translation.y, "onCreate ran before frame 1")
        assertEquals(0f, transform.translation.x, "nothing was simulated yet")

        world.step(0.5f)
        assertEquals(0.5f, transform.translation.x, 1e-6f, "frame 1 updated the script with its dt")
        world.stop()
        assertFalse(scene.isRunning)
    }

    @Test
    fun Start_AnImmediateCompile_GivesTheSameFrameOne() {
        val (scene, transform) = scriptedScene(Executor(Runnable::run))
        val world = EnginePlayWorld(engine, scene)
        world.settle()
        world.start()
        world.step(0.5f)
        assertEquals(5f, transform.translation.y)
        assertEquals(0.5f, transform.translation.x, 1e-6f)
        world.stop()
    }
}
