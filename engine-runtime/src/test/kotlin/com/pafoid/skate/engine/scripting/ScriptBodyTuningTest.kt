package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.scripting.api.ScriptRigidBody
import com.pafoid.skate.engine.scripting.api.getComponent
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptEntityImpl
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptSceneImpl
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.scripting.runtime.ScriptSpawner
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Scripts tune a body's gravity scale and CCD, and list an entity's children. */
class ScriptBodyTuningTest {

    private class World {
        val scene = Scene()
        val truck = GameObject("Truck").addComponent(Transform()).also { scene.addChild(it) }
        val thrower = GameObject("Thrower").addComponent(Transform()).also { scene.addChild(it) }

        init {
            listOf("Cab", "Wheel", "Bed").forEach { truck.addChild(GameObject(it).addComponent(Transform())) }
        }
    }

    private fun spawnedBall(w: World = World()): GameObject {
        val api = ScriptSceneImpl({ w.scene }, spawner = object : ScriptSpawner {})
        return (assertNotNull(api.spawnPrimitive("cube", body = "dynamic")) as ScriptEntityImpl).gameObject
    }

    @Test
    fun GravityScale_WritesTheComponent_AndALiveBody_IgnoringNaN() {
        val ball = spawnedBall()
        val raw = mockk<IRigidBodyHandle>(relaxed = true)
        every { raw.gravityScale } returns 1f
        ball.getComponent<RigidBody3D>()!!.rawBody = raw
        val body = assertNotNull(ScriptEntityImpl(ball).getComponent<ScriptRigidBody>())

        body.gravityScale = 0.25f
        body.gravityScale = Float.NaN

        assertEquals(0.25f, body.gravityScale)
        assertEquals(0.25f, ball.getComponent<RigidBody3D>()!!.gravityScale)
        verify(exactly = 1) { raw.gravityScale = 0.25f }
    }

    @Test
    fun UseCCD_BeforeTheBodyExists_IsReadWhenItIsBuilt() {
        val ball = spawnedBall()
        val body = assertNotNull(ScriptEntityImpl(ball).getComponent<ScriptRigidBody>())

        body.useCCD = true

        assertTrue(body.useCCD)
        assertTrue(ball.getComponent<RigidBody3D>()!!.useCCD)
    }

    @Test
    fun UseCCD_OnALiveBody_SweepsAtOnce_AndTurnsOff() {
        val ball = spawnedBall()
        val raw = mockk<IRigidBodyHandle>(relaxed = true)
        ball.getComponent<RigidBody3D>()!!.rawBody = raw
        val body = assertNotNull(ScriptEntityImpl(ball).getComponent<ScriptRigidBody>())

        body.useCCD = true
        body.useCCD = true // unchanged: no second call
        body.useCCD = false

        // The 1 m cube (half extent 1, scale 0.5) sweeps a sphere half its smallest half extent: 0.25 m.
        verify(exactly = 1) { raw.setContinuousCollision(0.25f, 0.25f) }
        verify(exactly = 1) { raw.setContinuousCollision(0f, 0f) }
        assertFalse(body.useCCD)
    }

    @Test
    fun CharacterBody_ScalesGravity_ButHasNoCCD() {
        val walker = GameObject("Walker").addComponent(Transform()).addComponent(CharacterBody3D())
        val body = assertNotNull(ScriptEntityImpl(walker).getComponent<ScriptRigidBody>())

        body.gravityScale = 0f
        body.useCCD = true

        assertEquals(0f, walker.getComponent<CharacterBody3D>()!!.gravityScale)
        assertFalse(body.useCCD)
    }

    @Test
    fun Children_ListsTheDirectChildrenInOrder() {
        val w = World()
        w.truck.children[1].addChild(GameObject("Hub").addComponent(Transform()))

        assertEquals(listOf("Cab", "Wheel", "Bed"), ScriptEntityImpl(w.truck).children.map { it.name })
        assertEquals(emptyList(), ScriptEntityImpl(w.thrower).children)
    }

    // The same scenario in each language: spawn a dynamic ball, tune its body, list the truck's parts.

    private fun play(host: ScriptHost, path: String, source: String) {
        val w = World()
        val errors = mutableListOf<ScriptError>()
        val logs = mutableListOf<String>()
        val rt = ScriptRuntime(
            ScriptHostRegistry().apply { register(host) },
            services = ScriptServices(spawner = object : ScriptSpawner {}),
            sceneRoot = { w.scene },
            onError = { errors += it },
            logSink = { _, m -> logs += m.substringAfter("] ") },
            readSource = { source },
        )
        rt.update(listOf(ScriptComponent(path).also { w.thrower.addComponent(it) }), 0.1f)

        assertEquals(emptyList(), errors)
        assertEquals(listOf("body 0.5 true", "parts 3 Cab,Wheel,Bed"), logs)
        val ball = assertNotNull(w.scene.children.firstOrNull { it.name == "Sphere" })
        val rb = assertNotNull(ball.getComponent<RigidBody3D>())
        assertEquals(0.5f, rb.gravityScale)
        assertTrue(rb.useCCD)
    }

    @Test
    fun KotlinScript_TunesASpawnedBody_AndListsChildren() {
        play(
            KotlinScriptHost(), "Thrower.kts",
            """
            onCreate { ctx ->
                val ball = ctx.scene.spawnPrimitive("sphere", Vector3f(0f, 2f, 0f), null, "dynamic")!!
                val body = ball.getComponent<ScriptRigidBody>()!!
                body.gravityScale = 0.5f
                body.useCCD = true
                ctx.log.info("body ${'$'}{body.gravityScale} ${'$'}{body.useCCD}")
                val parts = ctx.scene.find("Truck")!!.children
                ctx.log.info("parts ${'$'}{parts.size} ${'$'}{parts.joinToString(",") { it.name }}")
            }
            """.trimIndent(),
        )
    }

    @Test
    fun LuaScript_TunesASpawnedBody_AndListsChildren() {
        play(
            LuaScriptHost(), "thrower.lua",
            """
            function onCreate(ctx)
              local ball = ctx.scene.spawnPrimitive("sphere", {x = 0, y = 2, z = 0}, nil, "dynamic")
              local body = ball.getComponent("RigidBody")
              body.gravityScale = 0.5
              body.useCCD = true
              ctx.log.info("body " .. body.gravityScale .. " " .. tostring(body.useCCD))
              local parts = ctx.scene.find("Truck").children
              local names = {}
              for i = 1, #parts do names[i] = parts[i].name end
              ctx.log.info("parts " .. #parts .. " " .. table.concat(names, ","))
            end
            """.trimIndent(),
        )
    }
}
