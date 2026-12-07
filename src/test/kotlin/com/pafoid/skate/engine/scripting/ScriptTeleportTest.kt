package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.api.ScriptRigidBody
import com.pafoid.skate.engine.scripting.api.getComponent
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptEntityImpl
import com.pafoid.skate.engine.scripting.runtime.ScriptFacadeEnv
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import io.mockk.mockk
import org.joml.Vector3f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** SCR-16: scripts teleport rigid bodies (respawn, checkpoints) the way PhysicsSystem.teleport does. */
class ScriptTeleportTest {

    private class FakeHost(val script: Script) : ScriptHost {
        override val language = ScriptLanguage.LUA
        override val fileExtensions = setOf("fake")
        override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Success(object : ScriptFactory {
            override fun instantiate() = script
        })
    }

    private fun ball(at: Vector3f = Vector3f()) = GameObject("Marble").apply {
        addComponent(Transform(Vector3f(at)))
        addComponent(RigidBody3D(1f))
        addComponent(BoxCollider3D(Vector3f(0.25f)))
    }

    /** Real physics: a marble flying at 10 m/s is teleported by a script and rests at the target. */
    @Test
    fun TeleportedMovingBody_RestsAtTheTargetWithZeroVelocity() {
        NativeLibraryLoader().loadNativeLibrary()
        val scene = Scene("Level")
        scene.addComponent(ScenePhysicsComponent().apply { gravity.set(0f, 0f, 0f) })
        val marble = ball().also { scene.addChild(it) }
        var teleportAt = -1
        var frame = 0
        val script = object : Script {
            override fun onUpdate(ctx: ScriptContext, dt: Float) {
                frame++
                val body = ctx.entity.getComponent<ScriptRigidBody>() ?: return
                if (frame < 30) body.linearVelocity = Vector3f(10f, 0f, 0f) // keeps flying until the teleport
                if (frame == 30) {
                    teleportAt = frame
                    assertTrue(body.teleport(Vector3f(0f, 5f, -20f), Vector3f(0f, 90f, 0f)))
                }
            }
        }
        val component = ScriptComponent("respawn.fake").also { marble.addComponent(it) }
        val manager = SystemManager()
        val physics = PhysicsSystem(mockk<DebugRenderer>(relaxed = true), EventSystem())
        manager.addSystem(physics)
        val errors = mutableListOf<ScriptError>()
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(FakeHost(script)) },
            services = ScriptServices(teleport = physics::teleport),
            sceneRoot = { scene },
            onError = { errors += it },
            readSource = { "src" },
        )
        manager.loadScene(scene)
        manager.start()
        scene.start()
        scene.isRunning = true
        // One frame in engine order: physics (EARLY) then scripts.
        fun step() {
            manager.update(1f / 60f)
            runtime.update(listOf(component), 1f / 60f)
        }

        repeat(29) { step() }
        val body = marble.getComponent<RigidBody3D>()!!
        assertTrue(body.linearVelocity.x > 9f, "the marble flies before the teleport: ${body.linearVelocity}")

        repeat(31) { step() }

        assertEquals(emptyList(), errors)
        assertEquals(30, teleportAt)
        val position = marble.getComponent<Transform>()!!.translation
        assertEquals(0f, position.x, 1e-3f, "x: $position")
        assertEquals(5f, position.y, 1e-3f, "y: $position")
        assertEquals(-20f, position.z, 1e-3f, "z: $position")
        assertEquals(90f, marble.getComponent<Transform>()!!.rotation.y, 1e-2f)
        assertEquals(0f, body.linearVelocity.length(), 1e-4f)
        assertEquals(0f, body.angularVelocity.length(), 1e-4f)
    }

    @Test
    fun Teleport_WritesTheTransformAndCallsTheEngine_RotationIsOptional() {
        val marble = ball(Vector3f(1f, 2f, 3f)).apply { getComponent<Transform>()!!.rotation.set(0f, 45f, 0f) }
        val teleported = mutableListOf<GameObject>()
        val body = assertNotNull(ScriptEntityImpl(marble, ScriptFacadeEnv { teleported += it }).getComponent<ScriptRigidBody>())

        assertTrue(body.teleport(Vector3f(7f, 8f, 9f)))

        assertEquals(Vector3f(7f, 8f, 9f), marble.getComponent<Transform>()!!.translation)
        assertEquals(Vector3f(0f, 45f, 0f), marble.getComponent<Transform>()!!.rotation, "no rotation given: kept")
        assertEquals(listOf(marble), teleported)
    }

    @Test
    fun Teleport_NonFiniteInput_MovesNothing() {
        val marble = ball(Vector3f(1f, 2f, 3f))
        var calls = 0
        val body = ScriptEntityImpl(marble, ScriptFacadeEnv { calls++ }).getComponent<ScriptRigidBody>()!!

        assertFalse(body.teleport(Vector3f(Float.NaN, 0f, 0f)))
        assertFalse(body.teleport(Vector3f(), Vector3f(0f, Float.POSITIVE_INFINITY, 0f)))

        assertEquals(Vector3f(1f, 2f, 3f), marble.getComponent<Transform>()!!.translation)
        assertEquals(0, calls)
    }

    private class Run(host: ScriptHost, source: String, path: String) {
        val scene = Scene()
        val marble = GameObject("Marble").apply {
            addComponent(Transform())
            addComponent(RigidBody3D(1f))
        }.also { scene.addChild(it) }
        val teleported = mutableListOf<GameObject>()
        val errors = mutableListOf<ScriptError>()
        val logs = mutableListOf<String>()
        val component = ScriptComponent(path).also { marble.addComponent(it) }
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(host) },
            services = ScriptServices(teleport = { teleported += it }),
            sceneRoot = { scene },
            onError = { errors += it },
            logSink = { _, m -> logs += m },
            readSource = { source },
        )
    }

    @Test
    fun LuaScript_TeleportsItsBody() {
        val source = """
            function onUpdate(ctx, dt)
              local body = ctx.entity.getComponent("RigidBody")
              ctx.log.info(tostring(body.teleport({x = 1, y = 2, z = 3}, {x = 0, y = 180, z = 0})) .. " "
                .. tostring(body.teleport({x = 0/0, y = 0, z = 0})))
            end
        """.trimIndent()
        val run = Run(LuaScriptHost(), source, "respawn.lua")

        run.runtime.update(listOf(run.component), 0.1f)

        assertEquals(emptyList(), run.errors)
        assertTrue(run.logs.any { it.endsWith("true false") }, run.logs.toString())
        assertEquals(Vector3f(1f, 2f, 3f), run.marble.getComponent<Transform>()!!.translation)
        assertEquals(180f, run.marble.getComponent<Transform>()!!.rotation.y)
        assertEquals(listOf(run.marble), run.teleported)
    }

    @Test
    fun TypeScript_TeleportsItsBody_WithPlainVectors() {
        val source = """
            export function onUpdate(ctx: any, dt: number) {
              const body = ctx.entity.getComponent("RigidBody");
              ctx.log.info("moved " + body.teleport({ x: 4, y: 5.5, z: -6 }));
            }
        """.trimIndent()
        val host = TypeScriptHost()
        try {
            val run = Run(host, source, "respawn.ts")

            run.runtime.update(listOf(run.component), 0.1f)

            assertEquals(emptyList(), run.errors)
            assertTrue(run.logs.any { it.endsWith("moved true") }, run.logs.toString())
            assertEquals(Vector3f(4f, 5.5f, -6f), run.marble.getComponent<Transform>()!!.translation)
            assertEquals(listOf(run.marble), run.teleported)
        } finally {
            host.close()
        }
    }
}
