package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.scripting.api.ScriptHealth
import com.pafoid.skate.engine.scripting.api.getComponent
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptEntityImpl
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import com.pafoid.skate.engine.scripting.runtime.ScriptSceneImpl
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Scripts read an entity's health (read only) and restart the running scene, in every host. */
class ScriptHealthRestartTest {

    /** A Player with 40 of 100 health and the Director running the script under test. */
    private class Game(path: String, source: String, restart: (() -> Unit)?) {
        val events = EventSystem()
        val logger = LoggerService()
        val scene = Scene("arena")
        val errors = ArrayList<ScriptErrorEvent>()
        val health = HealthComponent(max = 100f, current = 40f)
        private val scripting = ScriptingSystem(
            logger, events,
            services = ScriptServices(restart = restart),
            compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == path) source.toByteArray() else null },
            hosts = ScriptHostRegistry().apply { register(KotlinScriptHost()); register(LuaScriptHost()) },
        )

        init {
            events.subscribe<ScriptErrorEvent> { errors += it }
            scene.addChild(GameObject("Player").addComponent(Transform()).addComponent(health))
            scene.addChild(GameObject("Director").addComponent(Transform()).addComponent(ScriptComponent(path)))
            scripting.init(scene)
            scene.isRunning = true
        }

        fun frame() = scripting.update(1f / 60f)

        fun said(): List<String> = logger.logs.map { it.message.substringAfter("] ") }
    }

    /** Frame 1 alive, frame 2 dead (the script asks twice), frame 3 the script is done. */
    private fun play(path: String, source: String) {
        var restarts = 0
        val game = Game(path, source) { restarts++ }
        game.frame()
        assertEquals(0, restarts)
        game.health.current = 0f
        game.health.dead = true
        game.frame()
        assertEquals(1, restarts, "two requests in one frame restart once")
        game.frame()

        assertEquals(emptyList(), game.errors.map { it.error })
        assertEquals(listOf("health 40 100 false true", "health 0 100 true true", "restart true true"), game.said())
        assertEquals(1, restarts)
        assertEquals(0f, game.health.current, "scripts do not write health")
    }

    @Test
    fun KotlinScript_ReadsHealth_AndRestartsOncePerFrame() = play("Assets/Scripts/Director.kts", KOTLIN)

    @Test
    fun LuaScript_ReadsHealth_IgnoresWrites_AndRestartsOncePerFrame() = play("Assets/Scripts/Director.lua", LUA)

    @Test
    fun Restart_IsFalse_WhenTheGameCannotRestart() {
        val game = Game("Assets/Scripts/Director.lua", "function onCreate(ctx) ctx.log.info('restart ' .. tostring(ctx.scene.restart())) end", restart = null)
        game.frame()
        game.frame()

        assertEquals(listOf("restart false"), game.said())
        assertFalse(ScriptSceneImpl({ Scene("s") }).restart(), "no switcher: no restart")
    }

    @Test
    fun HealthFacade_FollowsTheComponent_AndIsNullWithoutOne() {
        val health = HealthComponent(max = 50f)
        val player = ScriptEntityImpl(GameObject("Player").addComponent(Transform()).addComponent(health))
        val facade = assertNotNull(player.getComponent<ScriptHealth>())
        health.current = 12f
        health.dead = true

        assertEquals(12f, facade.current)
        assertEquals(50f, facade.max)
        assertEquals(true, facade.dead)
        assertEquals(12f, (player.component("Health") as ScriptHealth).current)
        assertNull(ScriptEntityImpl(GameObject("Crate").addComponent(Transform())).getComponent<ScriptHealth>())
        assertNull(ScriptEntityImpl(GameObject("Crate")).component("Health"))
    }

    @Test
    fun TypeScript_ReadsHealth_AndRestarts() {
        val scene = Scene("arena")
        scene.addChild(GameObject("Player").addComponent(Transform()).addComponent(HealthComponent(max = 100f, current = 0f, dead = true)))
        scene.addChild(GameObject("Director").addComponent(Transform()).addComponent(ScriptComponent("director.ts")))
        val source = """
            export function onCreate(ctx: any) {
              const h = ctx.scene.find("Player").getComponent("Health");
              ctx.log.info(["health", h.current, h.max, h.dead, ctx.entity.getComponent("Health") == null, ctx.scene.restart()].join(" "));
            }
        """.trimIndent()
        val logs = ArrayList<String>()
        val errors = ArrayList<ScriptError>()
        var restarts = 0
        val host = TypeScriptHost()
        try {
            val events = EventSystem()
            events.subscribe<ScriptErrorEvent> { errors += it.error }
            val logger = LoggerService()
            val scripting = ScriptingSystem(
                logger, events,
                services = ScriptServices(restart = { restarts++ }),
                compileExecutor = Executor(Runnable::run),
                readBytes = { if (it == "director.ts") source.toByteArray() else null },
                hosts = ScriptHostRegistry().apply { register(host) },
            )
            scripting.init(scene)
            scene.isRunning = true
            scripting.update(1f / 60f)
            logs += logger.logs.map { it.message.substringAfter("] ") }
        } finally {
            host.close()
        }

        assertEquals(emptyList(), errors)
        assertEquals(listOf("health 0 100 true true true"), logs)
        assertEquals(1, restarts)
    }
}

private val KOTLIN = """
    var done = false
    onUpdate { ctx, _ ->
        if (done) return@onUpdate
        val h = ctx.scene.find("Player")!!.getComponent<ScriptHealth>()!!
        val mine = ctx.entity.getComponent<ScriptHealth>() == null
        ctx.log.info("health ${'$'}{h.current.toInt()} ${'$'}{h.max.toInt()} ${'$'}{h.dead} ${'$'}mine")
        if (h.dead) {
            ctx.log.info("restart ${'$'}{ctx.scene.restart()} ${'$'}{ctx.scene.restart()}")
            done = true
        }
    }
""".trimIndent()

private val LUA = """
    local done = false
    function onUpdate(ctx, dt)
      if done then return end
      local h = ctx.scene.find("Player").getComponent("Health")
      h.current = 99
      h.dead = false
      local mine = ctx.entity.getComponent("Health") == nil
      ctx.log.info("health " .. math.floor(h.current) .. " " .. math.floor(h.max) .. " " .. tostring(h.dead) .. " " .. tostring(mine))
      if h.dead then
        ctx.log.info("restart " .. tostring(ctx.scene.restart()) .. " " .. tostring(ctx.scene.restart()))
        done = true
      end
    end
""".trimIndent()
