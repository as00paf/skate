package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.CharacterScenes.DT
import com.pafoid.skate.engine.physics3d.CharacterScenes.characterObject
import com.pafoid.skate.engine.physics3d.CharacterScenes.ground
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

class CharacterSyncTest {

    private fun scene(backend: PhysicsBackend, test: (IPhysics3D, CharacterSync) -> Unit) {
        val world = PhysicsBackends.create(backend)
        try {
            world.ground()
            test(world, CharacterSync { world })
        } finally {
            world.destroy()
        }
    }

    private fun CharacterSync.step(world: IPhysics3D, objects: List<GameObject>, steps: Int) {
        repeat(steps) {
            sync(objects, followEdits = false)
            beforeStep(DT)
            world.step(DT)
            afterStep()
        }
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun CharacterSync_Standing_FillsReadBackAndWritesTransform(backend: PhysicsBackend) = scene(backend) { world, sync ->
        val go = characterObject(Vector3f(0f, 0.02f, 0f))
        val body = go.requireComponent<CharacterBody3D>()
        sync.sync(listOf(go), followEdits = false)
        assertNotNull(body.rawCharacter)

        body.linearVelocity = Vector3f(1f, 0f, 0f)
        sync.step(world, listOf(go), 30)
        sync.writeTransforms(1f)

        assertEquals(CharacterGround.ON_GROUND, body.groundState)
        assertTrue(body.groundNormal.y > 0.95f)
        val t = go.requireComponent<Transform>().translation
        assertTrue(t.x > 0.2f, "walked: $t")
        assertEquals(0f, t.y, 0.05f)
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun CharacterSync_Held_StaysWherePut_AndGoesOnAtItsSpeedOnceLetGo(backend: PhysicsBackend) = scene(backend) { world, sync ->
        val go = characterObject(Vector3f(0f, 0.2f, 0f))
        val body = go.requireComponent<CharacterBody3D>()
        sync.sync(listOf(go), followEdits = false)
        body.held = true
        body.linearVelocity = Vector3f(4f, 0f, 0f)
        sync.step(world, listOf(go), 10)
        val feet = body.rawCharacter.orFail().getPosition(Vector3f())
        assertTrue(feet.distance(0f, 0.2f, 0f) < 1e-4f, "put at 0.2 m, now at $feet")
        assertEquals(4f, body.linearVelocity.x, 1e-3f, "still says how fast the move is")

        body.held = false
        sync.step(world, listOf(go), 1)
        body.rawCharacter.orFail().getPosition(feet)
        assertEquals(4f * DT, feet.x, 5e-3f)
        assertTrue(feet.y in 0.15f..0.2f, "falls, and is not pulled onto the ground: ${feet.y}")
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun CharacterSync_CrouchRequest_SwitchesCapsule(backend: PhysicsBackend) = scene(backend) { world, sync ->
        val go = characterObject(Vector3f(0f, 0f, 0f))
        val body = go.requireComponent<CharacterBody3D>()
        body.crouching = true
        sync.step(world, listOf(go), 3)
        assertTrue(body.isCrouched)

        body.crouching = false
        sync.step(world, listOf(go), 3)
        assertTrue(!body.isCrouched)
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun CharacterSync_Force_BecomesVelocityOnce(backend: PhysicsBackend) = scene(backend) { world, sync ->
        val go = characterObject(Vector3f(0f, 0f, 0f))
        val body = go.requireComponent<CharacterBody3D>()
        sync.step(world, listOf(go), 10)
        body.applyCentralForce(Vector3f(4200f, 0f, 0f))
        sync.step(world, listOf(go), 1)
        val vx = body.linearVelocity.x
        sync.step(world, listOf(go), 1)

        assertEquals(1f, vx, 0.1f)
        assertTrue(body.linearVelocity.x <= vx + 1e-3f, "applied once")
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun CharacterSync_SettingsEditAndTransformEdit_RebuildAndTeleport(backend: PhysicsBackend) = scene(backend) { world, sync ->
        val go = characterObject(Vector3f(0f, 0f, 0f))
        val body = go.requireComponent<CharacterBody3D>()
        sync.sync(listOf(go), followEdits = true)
        val first = body.rawCharacter
        val bodies = world.rigidBodyCount

        body.radius = 0.5f
        sync.sync(listOf(go), followEdits = true)
        assertNotSame(first, body.rawCharacter)
        assertEquals(bodies, world.rigidBodyCount, "the old character was removed")

        go.requireComponent<Transform>().translation.set(3f, 0f, 0f)
        sync.sync(listOf(go), followEdits = true)
        assertEquals(3f, body.rawCharacter.orFail().getPosition(Vector3f()).x, 1e-4f)

        sync.sync(emptyList(), followEdits = true)
        assertNull(body.rawCharacter)
        assertEquals(bodies - 1, world.rigidBodyCount)
    }
}
