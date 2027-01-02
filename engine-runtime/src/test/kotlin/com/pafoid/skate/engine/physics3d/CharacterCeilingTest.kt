package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.physics3d.CharacterScenes.box
import com.pafoid.skate.engine.physics3d.CharacterScenes.character
import com.pafoid.skate.engine.physics3d.CharacterScenes.characterObject
import com.pafoid.skate.engine.physics3d.CharacterScenes.feet
import com.pafoid.skate.engine.physics3d.CharacterScenes.ground
import com.pafoid.skate.engine.physics3d.CharacterScenes.walk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class CharacterCeilingTest {
    private fun onBackend(backend: PhysicsBackend, test: (IPhysics3D) -> Unit) {
        val world = PhysicsBackends.create(backend)
        try {
            test(world)
        } finally {
            world.destroy()
        }
    }

    private fun IPhysics3D.standing() =
        character(characterObject(Vector3f(), CharacterBody3D(radius = 0.25f, height = TALL - 0.5f)))

    private fun IPhysics3D.ceiling(height: Float) =
        box(Vector3f(3f, height + 0.5f, 0f), Vector3f(1f, 0.5f, 2f))

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun Character_ThreeCentimetresLowerThanACeiling_WalksUnderIt(backend: PhysicsBackend) =
        onBackend(backend) { world ->
            world.ground()
            world.ceiling(TALL + 0.03f)
            val ch = world.standing()
            world.walk(ch, 2.5f, 0f, 120)
            assertTrue(ch.feet().x > 4f, "stopped at ${ch.feet()}")
        }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun Character_FloatingIntoACeilingsEdgeWithItsHead_SlidesUnderIt(backend: PhysicsBackend) =
        onBackend(backend) { world ->
            world.ceiling(TALL - 0.2f)
            val ch = world.standing()
            ch.gravityScale = 0f
            world.walk(ch, 2f, 0f, 180)
            assertTrue(ch.feet().x > 4f, "stopped at ${ch.feet()}")
        }

    private companion object {
        const val TALL = 1.82f
    }
}
