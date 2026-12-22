package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.save.GameSaves
import com.pafoid.skate.engine.assets.save.SaveGameStore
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
import com.pafoid.skate.engine.scripting.api.ScriptSaveEvents
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.runtime.GameScriptGame
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import com.pafoid.skate.engine.scripting.runtime.ScriptGameControls
import com.pafoid.skate.engine.scripting.runtime.ScriptSaveData
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.ui.PlayerSettings
import org.joml.Vector3f
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** `ctx.game` (master volume, language, quit) and `ctx.saves.data` (script state kept in save slots), in each host. */
class ScriptGameTest {
    @TempDir
    lateinit var dir: File

    /** What the engine side saw: the pause menu's volume, language and quit. */
    private class Controls {
        var volume = 1f
        var language = "en"
        var quits = 0
        val player = PlayerSettings(volume = { volume }, setVolume = { volume = it })
        val engine = ScriptGameControls(player, { language }, { language = it }, { quits++ })
    }

    private class KotlinHost(val script: Script) : ScriptHost {
        override val language = ScriptLanguage.KOTLIN
        override val fileExtensions = setOf("kts")
        override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Success(object : ScriptFactory {
            override fun instantiate() = script
        })
    }

    private inner class Game(path: String, source: String, host: ScriptHost, val game: Controls = Controls()) {
        val events = EventSystem()
        val logger = LoggerService()
        val errors = ArrayList<ScriptErrorEvent>()
        val scene = Scene("Level1")
        val data = ScriptSaveData()
        val saves = GameSaves(SaveGameStore(dir)).apply { register(data) }
        private val scripting = ScriptingSystem(
            logger, events,
            services = ScriptServices(saves = { saves }, game = game.engine, saveData = data),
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
    }

    /**
     * The menu flow the kit eval needed (G6): frame 1 sets the volume and language and saves the coins and the player's
     * position; frame 2 changes both, then loads the slot; frame 3 sees `saves.loaded` with the saved values back, and
     * quits (twice: the game quits once).
     */
    @Test
    fun KotlinScript_SetsVolumeAndLanguage_RestoresSavedState_AndQuits() {
        val script = object : Script {
            var frame = 0
            override fun onCreate(ctx: ScriptContext) {
                ctx.events.on(ScriptSaveEvents.LOADED) {
                    ctx.log.info("loaded coins=${ctx.saves.data["coins"]} at.z=${(ctx.saves.data["at"] as Vector3f).z}")
                    ctx.log.info("quit ${ctx.game.quit()} ${ctx.game.quit()}")
                }
            }

            override fun onUpdate(ctx: ScriptContext, dt: Float) {
                frame++
                when (frame) {
                    1 -> {
                        ctx.game.masterVolume = 0.25f
                        val switched = ctx.game.setLanguage("fr")
                        ctx.log.info("language $switched ${ctx.game.language} volume ${ctx.game.masterVolume}")
                        ctx.saves.data["coins"] = 7
                        ctx.saves.data["at"] = Vector3f(1f, 2f, 3f)
                        ctx.log.info("save ${ctx.saves.save("slot1")}")
                    }
                    2 -> {
                        ctx.saves.data["coins"] = 0
                        ctx.saves.data.remove("at")
                        ctx.log.info("load ${ctx.saves.load("slot1")} coins=${ctx.saves.data["coins"]}")
                    }
                }
            }
        }
        val game = Game("Player.kts", "", KotlinHost(script))

        game.frame()
        assertEquals(0.25f, game.game.volume)
        assertEquals("fr", game.game.language)
        game.frame()
        assertEquals(0, game.game.quits, "the loaded event comes before the next update")
        game.frame()

        assertEquals(
            listOf(
                "language true fr volume 0.25", "save true", "load true coins=7",
                "loaded coins=7 at.z=3.0", "quit true true",
            ),
            game.said(),
        )
        assertEquals(1, game.game.quits, "two quits in one frame quit once")
    }

    @Test
    fun LuaScript_SetsVolumeAndLanguage_RestoresSavedState_AndQuits() {
        val source = """
            local frame = 0
            function onCreate(ctx)
              ctx.events.on("saves.loaded", function()
                local at = ctx.saves.get("at")
                ctx.log.info("loaded " .. ctx.saves.get("coins") .. " " .. at.x .. " " .. at.z)
                ctx.log.info("quit " .. tostring(ctx.game.quit()))
              end)
            end
            function onUpdate(ctx, dt)
              frame = frame + 1
              if frame == 1 then
                ctx.game.masterVolume = 0.5
                local switched = tostring(ctx.game.setLanguage("fr"))
                ctx.log.info("language " .. switched .. " " .. ctx.game.language .. " " .. ctx.game.masterVolume)
                ctx.saves.set("coins", 7)
                ctx.saves.set("at", { x = 1, y = 2, z = 3 })
                ctx.log.info("save " .. tostring(ctx.saves.save("lua")))
              elseif frame == 2 then
                ctx.saves.set("coins", 0)
                ctx.log.info("load " .. tostring(ctx.saves.load("lua")) .. " " .. ctx.saves.get("coins"))
              end
            end
        """.trimIndent()
        val game = Game("Player.lua", source, KotlinHost(object : Script {}))

        repeat(3) { game.frame() }

        val expected = listOf("language true fr 0.5", "save true", "load true 7", "loaded 7 1 3", "quit true")
        assertEquals(expected, game.said())
        assertEquals(0.5f, game.game.volume)
        assertEquals("fr", game.game.language)
        assertEquals(1, game.game.quits)
    }

    @Test
    fun LuaScript_ReadsAndSetsThePlayerSettings() {
        val source = """
            function onUpdate(ctx, dt)
              local game = ctx.game
              ctx.log.info(game.frameRate .. " " .. tostring(game.fullscreen) .. " " .. table.concat(game.frameRates, ","))
              game.frameRate = "60"
              game.fullscreen = not game.fullscreen
              ctx.log.info(game.frameRate .. " " .. tostring(game.fullscreen))
            end
        """.trimIndent()
        val game = Game("Player.lua", source, KotlinHost(object : Script {}))

        game.frame()

        assertEquals(listOf("project false project,30,60,120,144,uncapped", "60 true"), game.said())
    }

    @Test
    fun BadValues_ReturnFalseOrAreIgnored_WithAWarning() {
        val controls = Controls()
        val warnings = ArrayList<String>()
        val game = GameScriptGame(controls.engine, warnings::add)

        game.masterVolume = Float.NaN
        assertEquals(1f, controls.volume)
        game.masterVolume = 3f
        assertEquals(1f, controls.volume, "clamped to 1")
        game.masterVolume = -1f
        assertEquals(0f, controls.volume, "clamped to 0")
        assertFalse(game.setLanguage("français!"))
        assertTrue(game.setLanguage("pt-BR"))

        assertEquals("pt-BR", controls.language)
        assertEquals(2, warnings.size, warnings.toString())
    }

    @Test
    fun WithoutAnEngine_EveryCallFailsQuietly() {
        val warnings = ArrayList<String>()
        val game = GameScriptGame(ScriptGameControls(), warnings::add)

        game.masterVolume = 0.5f

        assertEquals(1f, game.masterVolume)
        assertFalse(game.setLanguage("fr"))
        assertFalse(game.quit())
        assertEquals(3, warnings.size)
        assertFalse(NoScriptGame.quit())
    }
}
