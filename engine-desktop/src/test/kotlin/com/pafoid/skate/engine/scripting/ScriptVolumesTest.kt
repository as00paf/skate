package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.audio.AudioConfig
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.audio.Mixer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import com.pafoid.skate.engine.scripting.runtime.ScriptGameControls
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.PlayerSettings
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals

/** A script of every language changes the volumes of the buses, and the next start of the game has them. */
class ScriptVolumesTest {
    @TempDir
    lateinit var dir: File

    /** One start of the game, with the project's mix applied after the player's settings as well as before. */
    private fun start(host: ScriptHost, path: String, source: String): Mixer {
        val logger = LoggerService()
        val events = EventSystem()
        val errors = ArrayList<String>()
        events.subscribe<ScriptErrorEvent> { errors += it.error.toString() }
        val mixer = Mixer()
        val store = GameSettingsStore(gameSettingsFileIn(dir), logger)
        val player = PlayerSettings(store = { store }, applyBusVolume = { bus, v -> mixer.bus(bus).playerVolume = v })
        player.applySavedVolumes()
        mixer.applyConfig(AudioConfig(musicVolume = 0.8f))
        val scripting = ScriptingSystem(
            logger, events,
            services = ScriptServices(game = ScriptGameControls(player)),
            compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == path) source.toByteArray() else null },
            hosts = ScriptHostRegistry().apply { register(host) },
        )
        val scene = Scene("Options")
        scene.addChild(GameObject("Options").addComponent(Transform()).addComponent(ScriptComponent(path)))
        scripting.init(scene)
        scene.isRunning = true
        scripting.update(1f / 60f)
        assertEquals(emptyList(), errors)
        return mixer
    }

    private fun check(host: ScriptHost, path: String, source: String) {
        val first = start(host, path, source)
        assertEquals(0.8f * 0.5f, first.sourceGain(BusId.MUSIC, 1f), 1e-5f)
        assertEquals(0.25f, first.sourceGain(BusId.SFX, 1f), 1e-5f)
        assertEquals(1f, first.sourceGain(BusId.UI, 1f), 1e-5f)

        val next = start(host, path, source)
        assertEquals(0.8f * 0.25f, next.sourceGain(BusId.MUSIC, 1f), 1e-5f, "half of what the last run kept")
        assertEquals(0.25f * 0.25f, next.sourceGain(BusId.SFX, 1f), 1e-5f)
    }

    @Test
    fun Kotlin_SetsTheBusVolumes_AndTheNextRunHasThem() = check(
        KotlinScriptHost(), "options.kts",
        """
        onCreate { ctx ->
            ctx.game.musicVolume *= 0.5f
            ctx.game.effectsVolume *= 0.25f
            ctx.game.uiVolume = 3f
        }
        """.trimIndent(),
    )

    @Test
    fun Lua_SetsTheBusVolumes_AndTheNextRunHasThem() = check(
        LuaScriptHost(), "options.lua",
        """
        function onCreate(ctx)
          ctx.game.musicVolume = ctx.game.musicVolume * 0.5
          ctx.game.effectsVolume = ctx.game.effectsVolume * 0.25
          ctx.game.uiVolume = 3
        end
        """.trimIndent(),
    )

    @Test
    fun TypeScript_SetsTheBusVolumes_AndTheNextRunHasThem() {
        val host = TypeScriptHost()
        try {
            check(
                host, "options.ts",
                """
                export function onCreate(ctx: any) {
                  ctx.game.musicVolume *= 0.5;
                  ctx.game.effectsVolume *= 0.25;
                  ctx.game.uiVolume = 3;
                }
                """.trimIndent(),
            )
        } finally {
            host.close()
        }
    }
}
