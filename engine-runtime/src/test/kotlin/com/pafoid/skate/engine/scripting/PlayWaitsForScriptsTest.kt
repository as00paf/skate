package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.Executor

/** Play holds the game until the scene's scripts have compiled, so nothing happens that they should have ruled. */
class PlayWaitsForScriptsTest {
    private val calls = mutableListOf<String>()
    private val compiles = ArrayDeque<Runnable>()

    private inner class Host : ScriptHost {
        override val language = ScriptLanguage.LUA
        override val fileExtensions = setOf("fake")

        override fun load(source: ScriptSource): ScriptLoadResult {
            if (source.path.startsWith("broken")) {
                return ScriptLoadResult.Failure(listOf(ScriptError(source.path, 1, null, "does not compile")))
            }
            return ScriptLoadResult.Success(object : ScriptFactory {
                override fun instantiate() = object : Script {
                    override fun onCreate(ctx: ScriptContext) { calls += "${source.path} starts" }
                }
            })
        }
    }

    /** Stands for the enemies: gameplay that runs with or without scripts. */
    private inner class Enemies : System() {
        var frames = 0

        override fun update(dt: Float) {
            if (scene.isRunning && frames++ == 0) calls += "enemies move"
        }
    }

    private val enemies = Enemies()
    private val engine = Engine().apply {
        startHeadless()
        systemManager.getSystem<ScriptingSystem>()?.let(systemManager::removeSystem)
        val scripting = ScriptingSystem(
            logger, eventSystem,
            compileExecutor = Executor { compiles.addLast(it) },
            readBytes = { "source".toByteArray() },
            hosts = ScriptHostRegistry().apply { register(Host()) },
        )
        systemManager.addSystem(scripting)
        systemManager.addSystem(enemies)
    }

    @AfterEach
    fun close() = engine.destroy()

    private fun play(vararg scripts: String) {
        val scene = Scene("Arena")
        scripts.forEach { path ->
            scene.addChild(GameObject(path).addComponent(Transform()).addComponent(ScriptComponent(path)))
        }
        engine.sceneManager.openScene(scene, forceSingle = true)
        engine.runtimePlaying = true
    }

    private fun step(times: Int = 1) = repeat(times) { engine.stepSimulation(1f / 60f) }

    private fun compileAll() {
        while (compiles.isNotEmpty()) compiles.removeFirst().run()
    }

    @Test
    fun Play_MovesNothingUntilEveryScriptCompiled_ThenStartsThemTogether() {
        play("arena.fake", "score.fake")
        step(10)
        repeat(3) { compiles.removeFirst().run() }
        step(10)
        assertEquals(emptyList<String>(), calls)
        assertTrue(engine.isHeldForLoading)

        compileAll()
        step(2)
        assertFalse(engine.paused)
        assertEquals(setOf("arena.fake starts", "score.fake starts", "enemies move"), calls.toSet())
    }

    @Test
    fun Play_GoesOnWithoutAScriptThatDoesNotCompile() {
        play("broken.fake", "arena.fake")
        step()
        compileAll()
        step(2)

        assertFalse(engine.paused)
        assertEquals(setOf("arena.fake starts", "enemies move"), calls.toSet())
    }

    @Test
    fun Play_WithoutScripts_StartsAtOnce() {
        play()
        step(2)
        assertEquals(listOf("enemies move"), calls)
    }

    @Test
    fun PausedWhileCompiling_StaysPausedOnceTheScriptsAreReady() {
        play("arena.fake")
        step()
        engine.setPaused(true)
        assertFalse(engine.isHeldForLoading)
        compileAll()
        step(3)
        assertTrue(engine.paused)
        assertEquals(emptyList<String>(), calls)

        engine.setPaused(false)
        step(2)
        assertEquals(setOf("arena.fake starts", "enemies move"), calls.toSet())
    }

    @Test
    fun InputTimeline_WaitsForTheGame() {
        play("arena.fake")
        val input = engine.systemManager.getSystem<InputSystem>().orFail()
        input.playTimeline(InputTimeline.parse("""{"frame": 5, "action": "ui.confirm", "press": true}"""))
        step(30)
        assertFalse(input.reader.isActionDown("ui.confirm"))

        compileAll()
        step(10)
        assertTrue(input.reader.isActionDown("ui.confirm"))
    }
}
