package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.scripting.api.NoScriptGame
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.GameScriptGame
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import com.pafoid.skate.engine.scripting.runtime.ScriptGameControls
import com.pafoid.skate.engine.scripting.runtime.ScriptPauseControl
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.ui.PauseRequested
import com.pafoid.skate.engine.ui.PauseSource
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * `ctx.game.paused` and `game.pause_requested`: a script with its own pause screen pauses on the first request
 * and resumes on the next, in each language. While paused the script gets its events but no `onUpdate`.
 */
class ScriptGamePauseTest {

    private class KotlinHost(val script: Script) : ScriptHost {
        override val language = ScriptLanguage.KOTLIN
        override val fileExtensions = setOf("kts")
        override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Success(object : ScriptFactory {
            override fun instantiate() = script
        })
    }

    /** A scene in Play whose pause is the engine's: setting it freezes the scene, as `SystemManager.paused` does. */
    private class Game(path: String, source: String, host: ScriptHost) {
        val events = EventSystem()
        val logger = LoggerService()
        val errors = ArrayList<ScriptErrorEvent>()
        val scene = Scene("Level1")
        var pauses = 0
        private val controls = ScriptGameControls(
            pause = ScriptPauseControl({ scene.isPaused }) { value ->
                pauses++
                scene.isPaused = value && scene.isRunning
            },
        )
        private val scripting = ScriptingSystem(
            logger, events,
            services = ScriptServices(game = controls),
            compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == path) source.toByteArray() else null },
            hosts = ScriptHostRegistry().apply { register(LuaScriptHost()); register(host) },
        )

        init {
            events.subscribe<ScriptErrorEvent> { errors += it }
            scene.addChild(GameObject("Player").addComponent(Transform()).addComponent(ScriptComponent(path)))
            scripting.init(scene)
            scene.isRunning = true
        }

        fun frame() = scripting.update(1f / 60f)

        fun said(): List<String> {
            assertEquals(emptyList(), errors.map { it.error })
            return logger.logs.map { it.message.substringAfter("] ") }
        }

        /**
         * Frame 1 runs; Escape pauses (frame 2 still updates: the request arrives before the scripts' update); frames
         * 3 and 4 are paused, then Android back resumes in frame 5 (no update) and frame 6 runs again.
         */
        fun pauseAndResume(): List<String> {
            frame()
            events.publish(PauseRequested(PauseSource.KEY))
            frame()
            assertTrue(scene.isPaused, "the script paused the game; errors: ${errors.map { it.error }}")
            frame()
            frame()
            events.publish(PauseRequested(PauseSource.BACK))
            frame()
            assertFalse(scene.isPaused, "the script resumed the game")
            frame()
            assertEquals(2, pauses)
            return said()
        }
    }

    private val expected = listOf("update", "key paused true", "update", "back paused false", "update")

    @Test
    fun KotlinScript_PausesAndResumes_OnPauseRequested() {
        val script = object : Script {
            override fun onCreate(ctx: ScriptContext) {
                ctx.events.on("game.pause_requested") { payload ->
                    ctx.game.paused = !ctx.game.paused
                    ctx.log.info("${(payload as Map<*, *>)["source"]} paused ${ctx.game.paused}")
                }
            }

            override fun onUpdate(ctx: ScriptContext, dt: Float) = ctx.log.info("update")
        }

        assertEquals(expected, Game("Player.kts", "", KotlinHost(script)).pauseAndResume())
    }

    @Test
    fun LuaScript_PausesAndResumes_OnPauseRequested() {
        val source = """
            function onCreate(ctx)
              ctx.events.on("game.pause_requested", function(e)
                ctx.game.paused = not ctx.game.paused
                ctx.log.info(e.source .. " paused " .. tostring(ctx.game.paused))
              end)
            end
            function onUpdate(ctx, dt)
              ctx.log.info("update")
            end
        """.trimIndent()

        assertEquals(expected, Game("Player.lua", source, KotlinHost(object : Script {})).pauseAndResume())
    }

    @Test
    fun TypeScript_PausesAndResumes_OnPauseRequested() {
        val source = """
            export function onCreate(ctx: any) {
              ctx.events.on("game.pause_requested", (e: any) => {
                ctx.game.paused = !ctx.game.paused;
                ctx.log.info(e.source + " paused " + ctx.game.paused);
              });
            }
            export function onUpdate(ctx: any, dt: number) {
              ctx.log.info("update");
            }
        """.trimIndent()
        val host = TypeScriptHost()
        try {
            assertEquals(expected, Game("Player.ts", source, host).pauseAndResume())
        } finally {
            host.close()
        }
    }

    @Test
    fun WithoutAnEngine_PausingWarns_AndStaysFalse() {
        val warnings = ArrayList<String>()
        val game = GameScriptGame(ScriptGameControls(), warnings::add)

        game.paused = true

        assertFalse(game.paused)
        assertEquals(listOf("The game cannot be paused here"), warnings)
        NoScriptGame.paused = true
        assertFalse(NoScriptGame.paused)
    }
}
