package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import io.mockk.mockk
import org.joml.Vector3f
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals

/** A played scene: the physics world's contacts reach a crate's Lua script with the floor's name and the impulse. */
class ScriptPhysicsPlayTest {

    @Test
    fun DroppedCrate_ScriptHearsTheFloorAndImpulse_ThenLeavingIt() {
        NativeLibraryLoader().loadNativeLibrary()
        val events = EventSystem()
        val logger = LoggerService()
        val scene = Scene().apply { addComponent(ScenePhysicsComponent().apply { gravity.set(0f, -9.81f, 0f) }) }
        fun box(name: String, at: Vector3f, half: Vector3f, mass: Float) = GameObject(name).apply {
            addComponent(Transform(Vector3f(at)))
            addComponent(RigidBody3D(mass))
            addComponent(BoxCollider3D(Vector3f(half)))
        }.also { scene.addChild(it) }
        box("Floor", Vector3f(0f, -0.5f, 0f), Vector3f(10f, 0.5f, 10f), 0f)
        val crate = box("Crate", Vector3f(0f, 1.2f, 0f), Vector3f(0.5f), 10f)
        val path = "crate.lua"
        val source = """
            function onCollisionEnter(ctx, hit) ctx.log.info("hit " .. hit.other.name .. " " .. math.floor(hit.impulse)) end
            function onCollisionExit(ctx, other) ctx.log.info("left " .. other.name) end
        """.trimIndent()
        crate.addComponent(ScriptComponent(path))
        val manager = SystemManager()
        manager.addSystem(PhysicsSystem(mockk(relaxed = true), events))
        manager.addSystem(
            ScriptingSystem(
                logger, events, compileExecutor = Executor(Runnable::run),
                readBytes = { if (it == path) source.toByteArray() else null },
                hosts = ScriptHostRegistry().apply { register(LuaScriptHost()) },
            ),
        )
        manager.loadScene(scene)
        manager.start()
        scene.start()
        scene.isRunning = true
        val dt = 1f / 60f

        repeat(45) { manager.update(dt) }
        crate.getComponent<RigidBody3D>()!!.linearVelocity = Vector3f(0f, 8f, 0f)
        repeat(20) { manager.update(dt) }

        // 10 kg after a 0.7 m fall: 10 × √(2 × 9.81 × 0.7) ≈ 37 N·s
        val said = logger.logs.map { it.message.substringAfter("] ") }
            .filter { it.startsWith("hit") || it.startsWith("left") }
        assertEquals(2, said.size, "$said")
        val impulse = said[0].substringAfterLast(' ').toInt()
        assertEquals("hit Floor", said[0].substringBeforeLast(' '))
        assertEquals(37f, impulse.toFloat(), 4f, said[0])
        assertEquals("left Floor", said[1])
    }
}
