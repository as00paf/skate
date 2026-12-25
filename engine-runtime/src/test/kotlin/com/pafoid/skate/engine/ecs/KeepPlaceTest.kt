package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.ecs.components.Transform
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class KeepPlaceTest {
    private fun pose(position: Vector3f, rotation: Vector3f, scale: Vector3f) = Transform(position, scale, rotation)
    private fun Transform.matrix() = Matrix4f().translationRotateScale(translation, orientation, scale)

    private val turned = pose(Vector3f(4f, 1f, -2f), Vector3f(20f, 70f, -35f), Vector3f(2.5f)).matrix()
    private val object3d = pose(Vector3f(-3f, 1f, 5f), Vector3f(10f, -40f, 80f), Vector3f(1f, 2f, 0.5f))

    private fun assertKept(from: Matrix4f, to: Matrix4f, transform: Transform) {
        val before = Matrix4f(from).mul(transform.matrix())
        assertTrue(transform.keepPlace(from, to))
        val after = Matrix4f(to).mul(transform.matrix())
        assertTrue(before.equals(after, 1e-3f), "expected\n$before\nwas\n$after")
    }

    @Test
    fun KeepPlace_UnderATurnedScaledParent_AndBack() {
        assertKept(Matrix4f(), turned, object3d)
        assertKept(turned, Matrix4f(), object3d)
        assertTrue(Vector3f(-3f, 1f, 5f).equals(object3d.translation, 1e-4f))
        assertTrue(Vector3f(1f, 2f, 0.5f).equals(object3d.scale, 1e-4f))
    }

    @Test
    fun KeepPlace_UnderAMirroredParent_AndWithANegativeOrZeroScale() {
        val mirrored = pose(Vector3f(1f), Vector3f(0f, 30f, 0f), Vector3f(-2f, 2f, 2f)).matrix()
        assertKept(Matrix4f(), mirrored, object3d)
        assertKept(Matrix4f(), turned, pose(Vector3f(1f), Vector3f(5f, 6f, 7f), Vector3f(1f, -2f, 0f)))
    }

    @Test
    fun KeepPlace_UnderAParentScaledUnevenly_ExactWhenAligned_ElseKeepsThePosition() {
        val uneven = pose(Vector3f(2f, 0f, 1f), Vector3f(0f, 45f, 0f), Vector3f(4f, 1f, 0.5f)).matrix()
        assertKept(Matrix4f(), uneven, pose(Vector3f(7f, 8f, 9f), Vector3f(0f, 45f, 0f), Vector3f(3f, 1f, 1f)))

        val position = Vector3f(object3d.translation)
        assertTrue(object3d.keepPlace(Matrix4f(), uneven))
        assertTrue(position.equals(uneven.transformPosition(Vector3f(object3d.translation)), 1e-4f))
        assertTrue(object3d.scale.isFinite && object3d.rotation.isFinite)
    }

    @Test
    fun KeepPlace_UnderAParentScaledToZero_ChangesNothing() {
        val before = Transform().apply { copyFrom(object3d) }
        assertFalse(object3d.keepPlace(Matrix4f(), Matrix4f().scale(1f, 0f, 1f)))
        assertEquals(before, object3d)
    }
}
