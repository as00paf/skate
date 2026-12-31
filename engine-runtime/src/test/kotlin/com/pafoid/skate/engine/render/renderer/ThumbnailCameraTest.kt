package com.pafoid.skate.engine.render.renderer

import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class ThumbnailCameraTest {
    private fun box(center: Vector3f, size: Vector3f): FloatArray =
        (0 until 8).flatMap { corner ->
            (0 until 3).map { axis -> center[axis] + size[axis] * (if (corner shr axis and 1 == 0) -0.5f else 0.5f) }
        }.toFloatArray()

    private fun assertFillsTile(vararg parts: FloatArray) {
        val camera = ThumbnailCamera.framing(parts.toList())
        val toClip = Matrix4f(camera.projection).mul(camera.view)
        val seen = parts.flatMap { it.toList().chunked(3) }
            .map { (x, y, z) -> toClip.transformProject(Vector3f(x, y, z)) }
        assertTrue(seen.all { abs(it.z) < 1f }, "clipped by the near or far plane: $seen")
        assertEquals(0.9f, seen.maxOf { maxOf(abs(it.x), abs(it.y)) }, 0.02f, "$seen")
    }

    @Test
    fun Framing_LongModelFarFromItsOrigin_FillsTheTile() =
        assertFillsTile(box(Vector3f(-160f, 0.4f, 65f), Vector3f(0.6f, 1.4f, 85f)))

    @Test
    fun Framing_VerySmallModel_FillsTheTile() = assertFillsTile(box(Vector3f(), Vector3f(0.07f, 0.09f, 0.06f)))

    @Test
    fun Framing_SmallModelFarFromItsOrigin_FillsTheTile() =
        assertFillsTile(box(Vector3f(300f, 5f, -200f), Vector3f(0.1f)))

    @Test
    fun Framing_PartsApart_AreAllInTheTile() =
        assertFillsTile(box(Vector3f(-20f, 0f, 0f), Vector3f(1f)), box(Vector3f(500f, 30f, 10f), Vector3f(4f)))
}
