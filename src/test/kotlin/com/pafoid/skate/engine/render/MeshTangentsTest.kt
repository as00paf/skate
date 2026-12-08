package com.pafoid.skate.engine.render

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.math.sqrt

/** REN-72: tangents of runtime meshes follow +u, stay perpendicular to the normal and are never zero. */
class MeshTangentsTest {
    @Test
    fun Tangents_FollowU_AndFallBackWhenUvsAreDegenerate() {
        // A quad in the XZ plane facing +Y, u along +X
        val positions = floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, -1f, 0f, 0f, -1f)
        val normals = floatArrayOf(0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f)
        val uvs = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)
        val indices = intArrayOf(0, 1, 2, 0, 2, 3)
        val t = MeshTangents.compute(positions, normals, uvs, indices)
        for (v in 0 until 4) {
            assertEquals(1f, t[v * 3], 1e-5f); assertEquals(0f, t[v * 3 + 1], 1e-5f); assertEquals(0f, t[v * 3 + 2], 1e-5f)
        }

        // No UVs at all (all zero): any unit vector perpendicular to the normal
        val flat = MeshTangents.compute(positions, normals, FloatArray(8), indices)
        for (v in 0 until 4) {
            val x = flat[v * 3]; val y = flat[v * 3 + 1]; val z = flat[v * 3 + 2]
            assertEquals(1f, sqrt(x * x + y * y + z * z), 1e-5f)
            assertEquals(0f, y, 1e-5f, "perpendicular to +Y")
        }
    }
}
