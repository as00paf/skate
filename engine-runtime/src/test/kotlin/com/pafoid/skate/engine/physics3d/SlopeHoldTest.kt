package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.physics3d.CharacterScenes.box
import com.pafoid.skate.engine.physics3d.CharacterScenes.character
import com.pafoid.skate.engine.physics3d.CharacterScenes.characterObject
import com.pafoid.skate.engine.physics3d.CharacterScenes.feet
import com.pafoid.skate.engine.physics3d.CharacterScenes.walk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class SlopeHoldTest {
    private fun on(
        backend: PhysicsBackend, degrees: Float, feet: Vector3f, play: IPhysics3D.(ICharacterHandle) -> Unit,
    ) {
        val world = PhysicsBackends.create(backend)
        try {
            world.box(Vector3f(), Vector3f(10f, 0.5f, 10f), rotationZ = degrees)
            world.play(world.character(characterObject(feet)))
        } finally {
            world.destroy()
        }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun SlopeHold_StandingOnAWalkableSlope_StaysThere(backend: PhysicsBackend) {
        for (degrees in listOf(10f, 20f, 40f)) {
            on(backend, degrees, Vector3f(0f, 0.8f, 0f)) { ch ->
                walk(ch, 0f, 0f, 60)
                walk(ch, 1f, 0f, 60)
                walk(ch, 0f, 0f, 10)
                val stood = ch.feet()
                walk(ch, 0f, 0f, 300)
                assertEquals(CharacterGround.ON_GROUND, ch.groundState)
                assertEquals(0f, ch.feet().distance(stood), 0.01f, "$degrees degrees")
            }
        }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun SlopeHold_TooSteepToWalk_SlidesDown(backend: PhysicsBackend) = on(backend, 60f, Vector3f(0f, 1.3f, 0f)) { ch ->
        walk(ch, 0f, 0f, 60)
        val stood = ch.feet()
        walk(ch, 0f, 0f, 60)
        assertTrue(ch.feet().y < stood.y - 0.03f, "from $stood to ${ch.feet()}")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun SlopeHold_CentrePastAnEdge_StillRollsOff(backend: PhysicsBackend) =
        on(backend, 0f, Vector3f(10.1f, 0.5f, 0f)) { ch ->
            walk(ch, 0f, 0f, 600)
            assertTrue(ch.feet().y < 0f, "stands at ${ch.feet()}")
        }
}
