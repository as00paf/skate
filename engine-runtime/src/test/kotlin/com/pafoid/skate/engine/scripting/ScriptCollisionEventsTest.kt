package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.events.Collision
import com.pafoid.skate.engine.events.CollisionEnded
import com.pafoid.skate.engine.events.Landing
import com.pafoid.skate.engine.events.PhysicsEvent
import com.pafoid.skate.engine.events.TriggerEntered
import com.pafoid.skate.engine.events.TriggerExited
import com.pafoid.skate.engine.scripting.api.ScriptCollision
import com.pafoid.skate.engine.scripting.api.ScriptContact
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.NoFacadeEnv
import com.pafoid.skate.engine.scripting.runtime.PhysicsEventBindings
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import org.joml.Vector3f
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Scripts hear collisions and trigger overlaps: per entity (`onCollisionEnter`, ...) and through `ctx.events`. */
class ScriptCollisionEventsTest {

    private class World {
        val scene = Scene()
        val snowball: GameObject = GameObject("Snowball").addComponent(Transform()).also { scene.addChild(it) }
        val wall: GameObject = GameObject("Wall").addComponent(Transform()).also { scene.addChild(it) }
        val gate: GameObject = GameObject("Gate").addComponent(Transform()).also { scene.addChild(it) }
    }

    @Test
    fun Bindings_CopyTheBackendVectors_AndSkipOtherPhysicsEvents() {
        val w = World()
        val point = Vector3f(1f, 2f, 3f)
        val collision = Collision(w.snowball, w.wall, point, Vector3f(0f, 1f, 0f), 42.5f)
        val (name, payload) = PhysicsEventBindings.scriptEventOf(collision, NoFacadeEnv)!!
        val hit = payload as ScriptCollision
        assertEquals("physics.collision", name)
        assertEquals(listOf("Snowball", "Wall"), listOf(hit.self.name, hit.other.name))
        assertEquals(point, hit.point)
        assertNotSame(point, hit.point, "the backend reuses its vectors")
        assertEquals(42.5f, hit.impulse)

        val gate = PhysicsEventBindings.scriptEventOf(TriggerEntered(w.gate, w.snowball), NoFacadeEnv)!!
        assertEquals("physics.trigger_entered", gate.first)
        val contact = gate.second as ScriptContact
        assertEquals(listOf("Gate", "Snowball"), listOf(contact.self.name, contact.other.name))
        fun nameOf(event: PhysicsEvent) = PhysicsEventBindings.scriptEventOf(event, NoFacadeEnv)?.first
        assertEquals("physics.collision_ended", nameOf(CollisionEnded(w.snowball, w.wall)))
        assertEquals("physics.trigger_exited", nameOf(TriggerExited(w.gate, w.snowball)))
        assertNull(nameOf(Landing(Vector3f(), 1f)))
    }

    // The same scenario in each language: a snowball hits a wall, bounces off, then flies through a gate.

    private fun play(host: ScriptHost, path: String, source: String): List<String> {
        val w = World()
        val errors = mutableListOf<ScriptError>()
        val logs = mutableListOf<String>()
        val rt = ScriptRuntime(
            ScriptHostRegistry().apply { register(host) },
            sceneRoot = { w.scene },
            onError = { errors += it },
            logSink = { _, m -> logs += m.substringAfter("] ") },
            readSource = { source },
        )
        val components = listOf(ScriptComponent(path).also { w.snowball.addComponent(it) })
        rt.update(components, 0.1f)

        rt.post(Collision(w.snowball, w.wall, Vector3f(), Vector3f(0f, 1f, 0f), 42.5f))
        rt.post(Collision(w.wall, w.snowball, Vector3f(), Vector3f(0f, -1f, 0f), 42.5f))
        rt.post(CollisionEnded(w.snowball, w.wall))
        rt.post(CollisionEnded(w.wall, w.snowball))
        rt.post(TriggerEntered(w.gate, w.snowball))
        rt.post(TriggerExited(w.gate, w.snowball))
        assertTrue(logs.isEmpty(), "delivered at the next update: $logs")
        rt.update(components, 0.1f)

        assertEquals(emptyList(), errors)
        return logs
    }

    private val expected = listOf(
        "event Snowball hit Wall", "event Wall hit Snowball",
        "hit Wall 42.5 up", "left Wall", "gate Gate", "passed Gate",
    )

    @Test
    fun KotlinScript_ReactsToTheOtherEntityAndImpulse() {
        val logs = play(
            KotlinScriptHost(), "Snowball.kts",
            """
            onCreate { ctx ->
                ctx.events.on("physics.collision") { e ->
                    val c = e as ScriptCollision
                    ctx.log.info("event ${'$'}{c.self.name} hit ${'$'}{c.other.name}")
                }
            }
            onCollisionEnter { ctx, hit ->
                ctx.log.info("hit ${'$'}{hit.other.name} ${'$'}{hit.impulse} ${'$'}{if (hit.normal.y > 0f) "up" else "down"}")
            }
            onCollisionExit { ctx, other -> ctx.log.info("left ${'$'}{other.name}") }
            onTriggerEnter { ctx, other -> ctx.log.info("gate ${'$'}{other.name}") }
            onTriggerExit { ctx, other -> ctx.log.info("passed ${'$'}{other.name}") }
            """.trimIndent(),
        )
        assertEquals(expected, logs)
    }

    @Test
    fun LuaScript_ReactsToTheOtherEntityAndImpulse() {
        val logs = play(
            LuaScriptHost(), "snowball.lua",
            """
            function onCreate(ctx)
              ctx.events.on("physics.collision", function(c) ctx.log.info("event " .. c.self.name .. " hit " .. c.other.name) end)
            end
            function onCollisionEnter(ctx, hit)
              local side = "down"
              if hit.normal.y > 0 then side = "up" end
              ctx.log.info("hit " .. hit.other.name .. " " .. hit.impulse .. " " .. side)
            end
            function onCollisionExit(ctx, other) ctx.log.info("left " .. other.name) end
            function onTriggerEnter(ctx, other) ctx.log.info("gate " .. other.name) end
            function onTriggerExit(ctx, other) ctx.log.info("passed " .. other.name) end
            """.trimIndent(),
        )
        assertEquals(expected, logs)
    }

    @Test
    fun ThrowingCollisionCallback_DisablesOnlyThatScript_WithFileAndLine() {
        val w = World()
        val errors = mutableListOf<ScriptError>()
        val source = "function onCollisionEnter(ctx, hit)\n  error('boom ' .. hit.other.name)\nend\n"
        val rt = ScriptRuntime(
            ScriptHostRegistry().apply { register(LuaScriptHost()) },
            sceneRoot = { w.scene },
            onError = { errors += it },
            readSource = { source },
        )
        val components = listOf(ScriptComponent("snowball.lua").also { w.snowball.addComponent(it) })
        rt.update(components, 0.1f)

        rt.post(Collision(w.snowball, w.wall, Vector3f(), Vector3f(), 1f))
        rt.update(components, 0.1f)
        rt.post(Collision(w.snowball, w.wall, Vector3f(), Vector3f(), 1f))
        rt.update(components, 0.1f)

        assertEquals(1, errors.size, "reported once, then the script is off: $errors")
        assertEquals("snowball.lua", errors[0].path)
        assertEquals(2, errors[0].line)
        assertTrue("boom Wall" in errors[0].message, errors[0].message)
    }

    @Test
    fun ScriptingSystem_SendsPublishedPhysicsEvents_DuringPlayOnly() {
        val w = World()
        val events = EventSystem()
        val logger = LoggerService()
        val path = "snowball.lua"
        val source = "function onCollisionEnter(ctx, hit) ctx.log.info('hit ' .. hit.other.name) end"
        val scripting = ScriptingSystem(
            logger, events, compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == path) source.toByteArray() else null },
            hosts = ScriptHostRegistry().apply { register(LuaScriptHost()) },
        )
        w.snowball.addComponent(ScriptComponent(path))
        scripting.init(w.scene)
        w.scene.isRunning = true
        scripting.update(1f / 60f)

        events.publish(Collision(w.snowball, w.wall, Vector3f(), Vector3f(), 3f))
        scripting.update(1f / 60f)
        w.scene.isRunning = false
        events.publish(Collision(w.snowball, w.wall, Vector3f(), Vector3f(), 3f))

        val hits = logger.logs.map { it.message.substringAfter("] ") }.filter { it.startsWith("hit") }
        assertEquals(listOf("hit Wall"), hits)
    }
}
