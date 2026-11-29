package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.terrain.TerrainChunkBuilder
import com.pafoid.skate.engine.terrain.TerrainPreset
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/** PHY-28: bodies over a streamed chunk without a collider freeze, and resume with their velocity once it arrives. */
class PhysicsSystemStreamedTerrainTest {
    companion object {
        @JvmStatic
        fun backends(): List<PhysicsBackend> = PhysicsBackends.core() + PhysicsBackend.SIMPLE
    }

    private val dt = 1f / 60f

    @ParameterizedTest
    @MethodSource("backends")
    fun bodyOverAMissingChunk_NeverFallsThrough_AndResumesWithItsVelocity(backend: PhysicsBackend) {
        val world = PhysicsBackends.create(backend)
        val physics = PhysicsSystem(mockk<DebugRenderer>(relaxed = true), physics3d = world)
        val manager = SystemManager().apply { addSystem(physics); start() }

        // 32 m streamed terrain in 2 × 2 chunks; chunk 3 (+x, +z) has not streamed in yet
        val terrain = TerrainComponent(sizeMetres = 32f, sampleSpacing = 1f, heightScaleMetres = 20f, chunkQuads = 16).apply {
            applyPreset(TerrainPreset.ROLLING_HILLS)
            runtime.ensureBuilt(key(projectSeed = 7L).copy(streamed = true), parallel = false)
        }
        val runtime = terrain.runtime
        val generator = runtime.generator!!
        for ((cx, cz) in listOf(0 to 0, 1 to 0, 0 to 1)) runtime.putChunk(TerrainChunkBuilder.build(generator, cx, cz))
        val field = runtime.heightField!!

        fun crate(name: String, x: Float, y: Float, z: Float) = GameObject(name).apply {
            addComponent(Transform(Vector3f(x, y, z)))
            addComponent(RigidBody3D(10f).apply { linearDamping = 0f; angularDamping = 0f })
            addComponent(BoxCollider3D(Vector3f(0.4f)))
        }
        val start = Vector3f(6f, field.heightAt(6f, 8f) + 4f, 8f)
        val over = crate("OverGap", start.x, start.y, start.z)
        val outside = crate("Outside", 60f, 2f, 0f)
        val scene = Scene().apply {
            addComponent(ScenePhysicsComponent())
            addChild(GameObject("Terrain").apply { addComponent(Transform()); addComponent(terrain) })
            addChild(over)
            addChild(outside)
        }
        manager.loadScene(scene)
        manager.update(dt)
        physics.onFrame(dt, 0f)
        val body = over.getComponent<RigidBody3D>()!!.rawBody!!
        body.linearVelocity = Vector3f(2f, -1f, 0f)

        scene.isRunning = true
        repeat(60) { manager.update(dt) }
        assertEquals(1, physics.frozenBodyCount, "$backend: only the body over the missing chunk freezes")
        val held = body.getLocation(Vector3f())
        assertEquals(0f, held.distance(start), 1e-3f, "$backend: frozen at $held, started at $start")
        assertTrue(outside.getComponent<RigidBody3D>()!!.rawBody!!.getLocation(Vector3f()).y < 0f, "$backend: outside the bounds it falls")

        // The chunk streams in: its collider is built on a worker and the body resumes
        runtime.putChunk(TerrainChunkBuilder.build(generator, 1, 1))
        var waited = 0
        while (physics.frozenBodyCount > 0 && waited++ < 500) {
            Thread.sleep(2)
            manager.update(dt)
        }
        assertEquals(0, physics.frozenBodyCount, "$backend: unfrozen once the collider arrived")
        assertTrue(runtime.colliderPresent[3])
        val v = body.linearVelocity
        assertEquals(2f, v.x, 0.1f, "$backend: resumed with its velocity, $v")

        repeat(180) { manager.update(dt) }
        val at = body.getLocation(Vector3f())
        val ground = field.heightAt(at.x, at.z)
        assertTrue(at.x > start.x + 0.5f, "$backend: kept moving along x, at $at")
        assertTrue(at.y > ground && at.y < ground + 1.5f, "$backend: rests on the terrain at $at (ground $ground)")
        world.destroy()
    }
}
