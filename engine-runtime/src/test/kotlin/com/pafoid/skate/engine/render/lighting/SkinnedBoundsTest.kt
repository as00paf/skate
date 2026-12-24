package com.pafoid.skate.engine.render.lighting

import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import io.mockk.every
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SkinnedBoundsTest {
    private val bind = ModelBounds(Vector3f(0f, 1f, 0f), 1f)
    private val world = Matrix4f().translate(3f, 0f, 0f).scale(2f)

    private fun skeleton(vararg palette: Matrix4f): SkeletonComponent = mockk {
        every { matrixPalette } returns arrayOf(*palette)
    }

    private fun blend(vertex: Vector3f, first: Matrix4f, second: Matrix4f): Vector3f =
        first.transformPosition(vertex, Vector3f()).lerp(second.transformPosition(vertex, Vector3f()), 0.3f)

    @Test
    fun RestPose_HasTheBindPoseBounds() {
        val center = Vector3f()
        val radius = SkinnedBounds().toWorld(bind, skeleton(Matrix4f(), Matrix4f()), world, center)
        assertEquals(Vector3f(3f, 2f, 0f), center)
        assertEquals(2f, radius, 1e-5f)
    }

    @Test
    fun ARagdollFarFromItsObject_IsFollowed_AndEveryBlendedVertexIsInside() {
        val bones = arrayOf(
            Matrix4f().translate(20f, 0f, 0f).rotateX(1f),
            Matrix4f().translate(21f, 1f, 0f).rotateZ(2f),
            Matrix4f().translate(20f, -1f, 2f),
        )
        val center = Vector3f()
        val radius = SkinnedBounds().toWorld(bind, skeleton(*bones), world, center)
        assertTrue(center.distance(3f, 0f, 0f) > 30f, "$center stayed at the object")
        val vertices = listOf(Vector3f(1f, 1f, 0f), Vector3f(0f, 0f, 0f), Vector3f(0f, 1f, -1f))
        val pairs = bones.flatMap { first -> bones.map { first to it } }
        val blended = vertices.flatMap { v -> pairs.map { (first, second) -> blend(v, first, second) } }
        assertTrue(blended.all { world.transformPosition(it).distance(center) <= radius + 1e-4f })
    }
}
