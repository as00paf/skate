package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.NavAgentComponent
import com.pafoid.skate.engine.ecs.components.NavAgentMode
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.AiSystem
import com.pafoid.skate.engine.ecs.systems.CombatSystem
import com.pafoid.skate.engine.ecs.systems.NavigationSystem
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.events.AiStateChanged
import com.pafoid.skate.engine.events.NoiseEvent
import com.pafoid.skate.engine.gameplay.ai.AiState
import com.pafoid.skate.engine.gameplay.ai.SightWorld
import com.pafoid.skate.engine.gameplay.navigation.FakeNavWorld
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.SceneScriptNavigation
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import org.joml.Vector3f
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * SCR-20 (GPL-74 slice SCR-a): a game script finds paths, steers a Nav Agent, reads and drives enemy AIs, hears their
 * events and makes noises they hear, the same way in Kotlin Script and Lua, against the real AI and navigation systems.
 */
class ScriptNavigationAiTest {

    /**
     * A baked 60 × 60 m floor with: a Player; a Watcher (enemy, no weapon) 10 m in front of it that sees it; a Sleeper
     * 22 m away with its back to it; a kinematic Runner agent; the Director, running the script under test.
     */
    private class Arena(path: String, source: String) {
        val events = EventSystem()
        val logger = LoggerService()
        val scene = Scene("arena")
        val noises = ArrayList<NoiseEvent>()
        val changes = ArrayList<AiStateChanged>()
        val errors = ArrayList<ScriptErrorEvent>()
        private val sight = SightWorld()
        private val floor = FakeNavWorld().apply { floor(30f) }
        private val navigation = NavigationSystem { floor }
        private val combat = CombatSystem(events) { sight }
        private val ai = AiSystem(events, navigation, combat, { sight })
        private val scripting = ScriptingSystem(
            logger, events,
            services = ScriptServices(navigation = SceneScriptNavigation(navigation::navigationAt)),
            compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == path) source.toByteArray() else null },
            hosts = ScriptHostRegistry().apply { register(KotlinScriptHost()); register(LuaScriptHost()) },
        )

        val player: GameObject = GameObject("Player").addComponent(Transform(Vector3f(0f, 0f, 10f)))
            .addComponent(HealthComponent(max = 100f)).addComponent(PlayerController())
        val watcher = enemy("Watcher", Vector3f(), yawDeg = 0f)
        val sleeper = enemy("Sleeper", Vector3f(0f, 0f, -12f), yawDeg = 180f)
        val runner: GameObject = GameObject("Runner").addComponent(Transform(Vector3f(5f, 0f, 0f)))
            .addComponent(NavAgentComponent(mode = NavAgentMode.KINEMATIC))
        val director: GameObject = GameObject("Director").addComponent(Transform()).addComponent(ScriptComponent(path))

        init {
            events.subscribe<NoiseEvent> { noises += it }
            events.subscribe<AiStateChanged> { changes += it }
            events.subscribe<ScriptErrorEvent> { errors += it }
            scene.addChild(GameObject("Navigation").addComponent(Transform()).addComponent(NavigationComponent(size = Vector3f(60f, 6f, 60f), cellSize = 0.5f)))
            listOf(player, watcher, sleeper, runner, director).forEach(scene::addChild)
            listOf<System>(navigation, combat, ai, scripting).forEach { it.init(scene) }
            scene.isRunning = true
        }

        private fun enemy(name: String, at: Vector3f, yawDeg: Float): GameObject =
            GameObject(name).addComponent(Transform(Vector3f(at)).also { it.rotation.y = yawDeg })
                .addComponent(HealthComponent(max = 100f))
                .addComponent(InputStateComponent(source = InputSource.AI))
                .addComponent(PlayerController())
                .addComponent(NavAgentComponent())
                .addComponent(AiComponent(tuning = AiProfile(reactionTime = 0.2f, alertAllies = 0f, wanderRadius = 0f)))

        fun frames(n: Int) = repeat(n) {
            listOf(navigation, combat, ai, scripting).forEach { it.update(1f / 60f) }
        }

        /** What the script logged, without the `[path] ` prefix. */
        fun said(): List<String> = logger.logs.map { it.message.substringAfter("] ") }
    }

    private fun play(path: String, source: String) {
        val arena = Arena(path, source)
        arena.frames(60)

        assertEquals(emptyList(), arena.errors.map { it.error })
        val said = arena.said()
        listOf(
            "path COMPLETE true true true",
            "walkable true false",
            "off FAILED 0",
            "near true true",
            "dest true true true",
            "target Player true",
            "stopped IDLE true",
            "ai IDLE false false enemy",
            "spotted Watcher -> Player",
            "state Watcher IDLE -> ALERT",
            "state Sleeper IDLE -> INVESTIGATE",
            "force true",
            "alert true",
            "state Sleeper INVESTIGATE -> CHASE",
            "sleeper target Player",
        ).forEach { assertTrue(it in said, "\"$it\" in $said") }
        assertTrue(said.any { it.startsWith("state Watcher ") && it.endsWith(" -> FLEE") }, "the forced state reaches the handlers: $said")

        val noise = arena.noises.single { it.source === arena.director }
        assertEquals(10f, noise.loudness)
        assertEquals(Vector3f(0f, 0f, -12f), noise.position)
        assertSame(arena.player, arena.sleeper.getComponent<AiComponent>()!!.target)
        assertTrue(arena.changes.any { it.ai === arena.watcher && it.to == AiState.FLEE })
    }

    @Test
    fun LuaScript_FindsPaths_SteersAgents_DrivesAndHearsAis() = play("Assets/Scripts/Arena.lua", LUA)

    @Test
    fun KotlinScript_FindsPaths_SteersAgents_DrivesAndHearsAis() = play("Assets/Scripts/Arena.kts", KOTLIN)
}

private val LUA = """
    local frame = 0
    local function v(x, y, z) return { x = x, y = y, z = z } end

    function onCreate(ctx)
      ctx.events.on("ai.target_spotted", function(e) ctx.log.info("spotted " .. e.entity.name .. " -> " .. e.target.name) end)
      ctx.events.on("ai.state_changed", function(e) ctx.log.info("state " .. e.entity.name .. " " .. e.from .. " -> " .. e.to) end)
      local nav = ctx.navigation
      local path = nav.findPath(v(-10, 0, -10), v(10, 0, 10))
      ctx.log.info("path " .. path.status .. " " .. tostring(path.complete) .. " " .. tostring(#path.points >= 2) .. " " .. tostring(path.length > 25))
      ctx.log.info("walkable " .. tostring(nav.isWalkable(v(0, 0, 0))) .. " " .. tostring(nav.isWalkable(v(50, 0, 0))))
      local off = nav.findPath(v(50, 0, 50), v(0, 0, 0))
      ctx.log.info("off " .. off.status .. " " .. #off.points)
      ctx.log.info("near " .. tostring(nav.nearestWalkable(v(0, 0.5, 0)) ~= nil) .. " " .. tostring(nav.nearestWalkable(v(80, 0, 80), 1) == nil))
      local agent = ctx.scene.find("Runner").getComponent("NavAgent")
      local set = agent.setDestination(v(5, 0, 8), true)
      ctx.log.info("dest " .. tostring(set) .. " " .. tostring(agent.destination.z == 8) .. " " .. tostring(agent.run))
      agent.target = ctx.scene.find("Player")
      ctx.log.info("target " .. agent.target.name .. " " .. tostring(agent.destination == nil))
      agent.stop()
      ctx.log.info("stopped " .. agent.status .. " " .. tostring(agent.target == nil))
      local ai = ctx.scene.find("Sleeper").getComponent("Ai")
      ctx.log.info("ai " .. ai.state .. " " .. tostring(ai.forceState("bogus")) .. " " .. tostring(ai.forceState("dead")) .. " " .. ai.faction)
    end

    function onUpdate(ctx, dt)
      frame = frame + 1
      local sleeper = ctx.scene.find("Sleeper")
      if frame == 1 then
        ctx.events.publishNoise(sleeper.transform.position, 10)
      elseif frame == 30 then
        ctx.log.info("force " .. tostring(ctx.scene.find("Watcher").getComponent("Ai").forceState("FLEE")))
      elseif frame == 40 then
        ctx.log.info("alert " .. tostring(sleeper.getComponent("Ai").alert(ctx.scene.find("Player"))))
      elseif frame == 50 then
        local t = sleeper.getComponent("Ai").target
        ctx.log.info("sleeper target " .. (t and t.name or "none"))
      end
    end
""".trimIndent()

private val KOTLIN = """
    var frame = 0
    fun v(x: Float, y: Float, z: Float) = Vector3f(x, y, z)

    onCreate { ctx ->
        ctx.events.on(ScriptAiEvents.TARGET_SPOTTED) { e -> (e as ScriptAiTargetSpotted).let { ctx.log.info("spotted ${'$'}{it.entity.name} -> ${'$'}{it.target.name}") } }
        ctx.events.on(ScriptAiEvents.STATE_CHANGED) { e -> (e as ScriptAiStateChange).let { ctx.log.info("state ${'$'}{it.entity.name} ${'$'}{it.from} -> ${'$'}{it.to}") } }
        val nav = ctx.navigation
        val path = nav.findPath(v(-10f, 0f, -10f), v(10f, 0f, 10f))
        ctx.log.info("path ${'$'}{path.status} ${'$'}{path.complete} ${'$'}{path.points.size >= 2} ${'$'}{path.length > 25f}")
        ctx.log.info("walkable ${'$'}{nav.isWalkable(v(0f, 0f, 0f))} ${'$'}{nav.isWalkable(v(50f, 0f, 0f))}")
        val off = nav.findPath(v(50f, 0f, 50f), v(0f, 0f, 0f))
        ctx.log.info("off ${'$'}{off.status} ${'$'}{off.points.size}")
        ctx.log.info("near ${'$'}{nav.nearestWalkable(v(0f, 0.5f, 0f)) != null} ${'$'}{nav.nearestWalkable(v(80f, 0f, 80f), 1f) == null}")
        val agent = ctx.scene.find("Runner")!!.getComponent<ScriptNavAgent>()!!
        val set = agent.setDestination(v(5f, 0f, 8f), run = true)
        ctx.log.info("dest ${'$'}set ${'$'}{agent.destination?.z == 8f} ${'$'}{agent.run}")
        agent.target = ctx.scene.find("Player")
        ctx.log.info("target ${'$'}{agent.target?.name} ${'$'}{agent.destination == null}")
        agent.stop()
        ctx.log.info("stopped ${'$'}{agent.status} ${'$'}{agent.target == null}")
        val ai = ctx.scene.find("Sleeper")!!.getComponent<ScriptAi>()!!
        ctx.log.info("ai ${'$'}{ai.state} ${'$'}{ai.forceState("bogus")} ${'$'}{ai.forceState("dead")} ${'$'}{ai.faction}")
    }

    onUpdate { ctx, _ ->
        frame++
        val sleeper = ctx.scene.find("Sleeper")!!
        when (frame) {
            1 -> ctx.events.publishNoise(sleeper.transform.position, 10f)
            30 -> ctx.log.info("force ${'$'}{ctx.scene.find("Watcher")!!.getComponent<ScriptAi>()!!.forceState("FLEE")}")
            40 -> ctx.log.info("alert ${'$'}{sleeper.getComponent<ScriptAi>()!!.alert(ctx.scene.find("Player")!!)}")
            50 -> ctx.log.info("sleeper target ${'$'}{sleeper.getComponent<ScriptAi>()!!.target?.name ?: "none"}")
        }
    }
""".trimIndent()
