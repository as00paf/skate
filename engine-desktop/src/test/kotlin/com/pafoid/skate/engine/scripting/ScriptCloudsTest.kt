package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.config.EnvironmentPreset
import com.pafoid.skate.engine.ecs.systems.EnvironmentClockSystem
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.render.clouds.CloudWeather
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScriptCloudsTest {

    /** The script eases to coverage 0.5 in half a second, then, once there, to CLOUDY in one second. */
    private fun play(extension: String, source: String, host: ScriptHost) {
        val path = "Assets/Scripts/Weather.$extension"
        val events = EventSystem()
        val logger = LoggerService()
        val errors = ArrayList<ScriptErrorEvent>()
        events.subscribe<ScriptErrorEvent> { errors += it }
        val scripting = ScriptingSystem(
            logger, events,
            compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == path) source.toByteArray() else null },
            hosts = ScriptHostRegistry().apply { register(host) },
        )
        val clouds = CloudLayerComponent(coverage = 0f)
        val scene = Scene("name")
        scene.addChild(GameObject("Weather").addComponent(Transform()).addComponent(ScriptComponent(path)))
        val clock = EnvironmentClockSystem()
        clock.init(scene)
        scripting.init(scene)
        scene.isRunning = true

        fun frames(count: Int) = repeat(count) {
            scripting.update(STEP)
            clock.fixedUpdate(STEP)
        }

        frames(1)
        assertEquals(emptyList(), errors.map { it.error })
        scene.addComponent(clouds)
        frames(16)
        assertTrue(clouds.coverage in 0.1f..0.4f, "${clouds.coverage}")
        frames(14)
        assertEquals(CloudWeather(0.5f, 2f, 0.7f, 1500f), CloudWeather.of(clouds))
        frames(30)
        assertTrue(clouds.transitioning)
        assertTrue(clouds.coverage in 0.55f..0.7f, "${clouds.coverage}")
        frames(32)

        assertEquals(emptyList(), errors.map { it.error })
        assertEquals(CloudWeather.of(EnvironmentPreset.CLOUDY), CloudWeather.of(clouds))
        val logs = logger.logs.map { it.message.substringAfter("] ") }
        assertEquals("no clouds", logs.first())
        assertEquals("refused true", logs.last())
        assertEquals(2, logs.count { it.startsWith("Cannot change the clouds") }, "$logs")
    }

    @Test
    fun KotlinScript_EasesTheClouds_ToAPreset() = play("kts", KOTLIN, KotlinScriptHost())

    @Test
    fun LuaScript_EasesTheClouds_ToAPreset() = play("lua", LUA, LuaScriptHost())

    @Test
    fun TypeScript_EasesTheClouds_ToAPreset() = play("ts", TYPESCRIPT, TypeScriptHost())
}

private const val STEP = 1f / 60f

private val KOTLIN = """
    var step = 0
    onUpdate { ctx, _ ->
        val clouds = ctx.scene.clouds
        if (clouds == null) ctx.log.info("no clouds")
        else if (step == 0) {
            step = 1
            clouds.applyPreset("clear_day")
            clouds.transitionTo(0f, 1f, 0f)
            clouds.applyPreset("no_fog")
            clouds.transitionTo(0.5f, 5f, 0.5f)
        } else if (step == 1 && !clouds.transitioning) {
            step = 2
            val refused = !clouds.transitionTo("SNOW", 1f) && !clouds.transitionTo(Float.NaN, 1f, 1f)
            clouds.transitionTo("CLOUDY", 1f)
            ctx.log.info("refused ${'$'}{refused && clouds.coverage == 0.5f && clouds.density == 2f}")
        }
    }
""".trimIndent()

private val LUA = """
    local step = 0
    function onUpdate(ctx, dt)
      local clouds = ctx.scene.clouds
      if clouds == nil then
        ctx.log.info("no clouds")
      elseif step == 0 then
        step = 1
        clouds.applyPreset("clear_day")
        clouds.transitionTo(0, 1, 0)
        clouds.applyPreset("no_fog")
        clouds.transitionTo(0.5, 5, 0.5)
      elseif step == 1 and not clouds.transitioning then
        step = 2
        local refused = not clouds.transitionTo("SNOW", 1) and not clouds.transitionTo(0 / 0, 1, 1)
        clouds.transitionTo("CLOUDY", 1)
        ctx.log.info("refused " .. tostring(refused and clouds.coverage == 0.5 and clouds.density == 2))
      end
    end
""".trimIndent()

private val TYPESCRIPT = """
    let step: number = 0;
    export function onUpdate(ctx: any, dt: number) {
      const clouds = ctx.scene.clouds;
      if (clouds === null) {
        ctx.log.info("no clouds");
      } else if (step === 0) {
        step = 1;
        clouds.applyPreset("clear_day");
        clouds.transitionTo(0, 1, 0);
        clouds.applyPreset("no_fog");
        clouds.transitionTo(0.5, 5, 0.5);
      } else if (step === 1 && !clouds.transitioning) {
        step = 2;
        const refused = !clouds.transitionTo("SNOW", 1) && !clouds.transitionTo(NaN, 1, 1);
        clouds.transitionTo("CLOUDY", 1);
        ctx.log.info("refused " + (refused && clouds.coverage === 0.5 && clouds.density === 2));
      }
    }
""".trimIndent()
