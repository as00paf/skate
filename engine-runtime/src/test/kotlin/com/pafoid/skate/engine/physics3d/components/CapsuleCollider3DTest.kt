package com.pafoid.skate.engine.physics3d.components

import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.physics3d.ColliderShape
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class CapsuleCollider3DTest {

    @Test
    fun `toShape returns Capsule description with correct properties`() {
        val collider = CapsuleCollider3D(radius = 0.8f, height = 2.0f, axis = 2)

        assertEquals(ColliderShape.Capsule(0.8f, 2.0f, 2), collider.toShape())
    }
}
