package com.pafoid.skate.templates

import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FpsArenaLookTest {
    @Test
    fun `every arena mesh fills exactly the box its collider has`() {
        (FpsArenaTemplate.ARENA + FpsRange.BOXES).forEach { box ->
            val mesh = box.look.mesh(box.half)
            assertTrue(mesh.max.equals(box.half, 1e-4f), "${box.name}: top ${mesh.max}, not ${box.half}")
            assertTrue(mesh.min.equals(Vector3f(box.half).negate(), 1e-4f), "${box.name}: bottom ${mesh.min}")
        }
    }
}
