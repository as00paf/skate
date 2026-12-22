package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.save.GameSaves
import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.assets.save.SaveGameStore
import com.pafoid.skate.engine.assets.save.SaveParticipant
import com.pafoid.skate.engine.assets.save.SaveSections
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptGameControls
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptSaveData
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.ui.PlayerSettings
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScriptSavesTest {
    @TempDir
    lateinit var dir: File

    /** A game system with one saved number, so a round trip is visible without a terrain. */
    private class Score(var value: Int = 0) : SaveParticipant {
        override fun write(save: SaveGame) = save.put(SaveSections.game("score"), byteArrayOf(value.toByte()))
        override fun read(save: SaveGame) { save[SaveSections.game("score")]?.let { value = it[0].toInt() } }
    }

    private class FakeHost(val script: Script) : ScriptHost {
        override val language = ScriptLanguage.LUA
        override val fileExtensions = setOf("fake")
        override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Success(object : ScriptFactory {
            override fun instantiate() = script
        })
    }

    private class Run(
        host: ScriptHost,
        source: String,
        path: String,
        saves: GameSaves?,
        game: ScriptGameControls = ScriptGameControls(),
        data: ScriptSaveData = ScriptSaveData(),
    ) {
        val scene = Scene("Island")
        val errors = mutableListOf<ScriptError>()
        val logs = mutableListOf<Pair<LogLevel, String>>()
        val component = ScriptComponent(path).also { scene.addChild(GameObject("Saver").addComponent(Transform()).addComponent(it)) }
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(host) },
            services = ScriptServices(saves = { saves }, game = game, saveData = data),
            sceneRoot = { scene },
            onError = { errors += it },
            logSink = { level, m -> logs += level to m },
            readSource = { source },
        )

        fun tick() = runtime.update(listOf(component), 0.1f)
        fun infos() = logs.filter { it.first == LogLevel.INFO }.map { it.second }
    }

    private fun saves(score: Score) = GameSaves(SaveGameStore(dir)).apply { register(score) }

    @Test
    fun KotlinApi_SavesThenLoadsASlot() {
        val score = Score(7)
        val results = mutableListOf<Any>()
        val script = object : Script {
            override fun onUpdate(ctx: ScriptContext, dt: Float) {
                if (ctx.state["saved"] == null) {
                    results += ctx.saves.save("slot-1")
                    ctx.state["saved"] = true
                } else {
                    results += ctx.saves.exists("slot-1")
                    results.add(ctx.saves.slots())
                    results += ctx.saves.load("slot-1")
                }
            }
        }
        val run = Run(FakeHost(script), "src", "s.fake", saves(score))

        run.tick()
        score.value = 0
        run.tick()

        assertEquals(listOf(true, true, listOf("slot-1"), true), results)
        assertEquals(7, score.value)
        assertTrue(File(dir, "slot-1.sksave").isFile)
        assertEquals(emptyList(), run.errors)
    }

    @Test
    fun Failures_ReturnFalseAndWarn_WithoutStoppingTheScript() {
        var updates = 0
        val results = mutableListOf<Boolean>()
        val script = object : Script {
            override fun onUpdate(ctx: ScriptContext, dt: Float) {
                updates++
                results += ctx.saves.save("bad name!")
                results += ctx.saves.load("empty")
                results += ctx.saves.delete("empty")
            }
        }
        val run = Run(FakeHost(script), "src", "s.fake", saves(Score()))

        run.tick()
        run.tick()

        assertEquals(2, updates, "the script keeps running")
        assertEquals(List(6) { false }, results)
        assertTrue(run.logs.any { it.first == LogLevel.WARN && it.second.contains("bad name!") }, run.logs.toString())
        assertEquals(emptyList(), run.errors)
    }

    @Test
    fun AnotherEngineVersionsSave_LoadsAsFalseWithAWarning() {
        GameSaves(SaveGameStore(dir, engineVersion = "0.0.1")).save("old", Scene())
        var loaded: Boolean? = null
        val script = object : Script {
            override fun onCreate(ctx: ScriptContext) { loaded = ctx.saves.load("old") }
        }
        val run = Run(FakeHost(script), "src", "s.fake", GameSaves(SaveGameStore(dir, engineVersion = "0.0.2")))

        run.tick()

        assertEquals(false, loaded)
        assertTrue(run.logs.any { it.first == LogLevel.WARN && it.second.contains("another engine version") }, run.logs.toString())
    }

    @Test
    fun WithoutSaves_EveryCallFailsQuietly() {
        val results = mutableListOf<Any>()
        val script = object : Script {
            override fun onCreate(ctx: ScriptContext) {
                results += ctx.saves.save("a")
                results += ctx.saves.load("a")
                results.add(ctx.saves.slots())
            }
        }
        val run = Run(FakeHost(script), "src", "s.fake", saves = null)

        run.tick()

        assertEquals(listOf(false, false, emptyList<String>()), results)
        assertEquals(emptyList(), run.errors)
    }

    @Test
    fun LuaScript_SavesThenLoadsASlot() {
        val score = Score(5)
        val source = """
            function onUpdate(ctx, dt)
              if ctx.state.get("saved") == nil then
                ctx.log.info("save " .. tostring(ctx.saves.save("lua")))
                ctx.state.set("saved", true)
              else
                local slots = ctx.saves.slots()
                ctx.log.info("load " .. tostring(ctx.saves.exists("lua")) .. " " .. slots[1] .. " " .. tostring(ctx.saves.load("lua")))
                ctx.log.info("delete " .. tostring(ctx.saves.delete("lua")) .. " " .. tostring(ctx.saves.exists("lua")))
              end
            end
        """.trimIndent()
        val run = Run(LuaScriptHost(), source, "saver.lua", saves(score))

        run.tick()
        score.value = 0
        run.tick()

        assertEquals(emptyList(), run.errors)
        assertEquals(5, score.value)
        assertEquals(listOf("save true", "load true lua true", "delete true false"), run.infos().map { it.substringAfter("] ") })
    }

    @Test
    fun TypeScript_SavesThenLoadsASlot() {
        val score = Score(9)
        val source = """
            let saved = false;
            export function onUpdate(ctx: any, dt: number) {
              if (!saved) {
                ctx.log.info("save " + ctx.saves.save("ts"));
                saved = true;
              } else {
                ctx.log.info("load " + ctx.saves.exists("ts") + " " + ctx.saves.slots().join(",") + " " + ctx.saves.load("ts"));
              }
            }
        """.trimIndent()
        val host = TypeScriptHost()
        try {
            val run = Run(host, source, "saver.ts", saves(score))

            run.tick()
            score.value = 0
            run.tick()

            assertEquals(emptyList(), run.errors)
            assertEquals(9, score.value)
            assertEquals(listOf("save true", "load true ts true"), run.infos().map { it.substringAfter("] ") })
        } finally {
            host.close()
        }
    }

    @Test
    fun TypeScript_ReadsAndSetsThePlayerSettings() {
        val source = """
            export function onUpdate(ctx: any, dt: number) {
              const game = ctx.game;
              ctx.log.info(game.frameRate + " " + game.fullscreen + " " + game.frameRates.join(","));
              game.masterVolume = 0.25;
              game.frameRate = 60;
              game.fullscreen = true;
              ctx.log.info(game.frameRate + " " + game.fullscreen + " " + game.masterVolume);
            }
        """.trimIndent()
        val player = PlayerSettings()
        val host = TypeScriptHost()
        try {
            val run = Run(host, source, "settings.ts", GameSaves(SaveGameStore(dir)), ScriptGameControls(player))

            run.tick()

            assertEquals(emptyList(), run.errors)
            val said = run.infos().map { it.substringAfter("] ") }
            assertEquals(listOf("project false project,30,60,120,144,uncapped", "60 true 0.25"), said)
            assertEquals("60", player.frameRate)
        } finally {
            host.close()
        }
    }

    /** `ctx.game` and the save data (`ctx.saves.get/set`) reach TypeScript, whose host lets only the script API in. */
    @Test
    fun TypeScript_SetsVolumeAndLanguage_QuitsAndRestoresSaveData() {
        val source = """
            let saved = false;
            export function onUpdate(ctx: any, dt: number) {
              if (!saved) {
                ctx.game.masterVolume = 0.5;
                ctx.saves.set("coins", 7);
                ctx.log.info("set " + ctx.game.setLanguage("fr") + " " + ctx.game.language + " " + ctx.game.masterVolume + " " + ctx.saves.save("ts"));
                saved = true;
              } else {
                ctx.saves.set("coins", 0);
                ctx.log.info("load " + ctx.saves.load("ts") + " " + ctx.saves.get("coins") + " " + ctx.game.quit());
              }
            }
        """.trimIndent()
        var volume = 1f
        var language = "en"
        var quits = 0
        val player = PlayerSettings(volume = { volume }, setVolume = { volume = it })
        val data = ScriptSaveData()
        val host = TypeScriptHost()
        try {
            val run = Run(
                host, source, "menu.ts", GameSaves(SaveGameStore(dir)).apply { register(data) },
                ScriptGameControls(player, { language }, { language = it }, { quits++ }), data,
            )

            run.tick()
            run.tick()

            assertEquals(emptyList(), run.errors)
            val said = run.infos().map { it.substringAfter("] ") }
            assertEquals(listOf("set true fr 0.5 true", "load true 7 true"), said)
            assertEquals(1, quits)
        } finally {
            host.close()
        }
    }
}
