package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.ecs.components.CameraFov
import com.pafoid.skate.templates.showcase.ShowcaseLayout.Footprint
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class ShowcaseFramingTest {

    private val pitch = 35f
    private val fov = 45f

    private fun farthestCornerOnScreen(footprint: Footprint, distance: Float): Float {
        val target = ShowcaseFraming.lookAt(footprint)
        val eye = ShowcaseFraming.backDirection(pitch).mul(distance).add(target)
        val viewProjection = Matrix4f()
            .perspective(Math.toRadians(fov.toDouble()).toFloat(), CameraFov.DEFAULT_REFERENCE_ASPECT, 0.1f, 1000f)
            .lookAt(eye, target, Vector3f(0f, 1f, 0f))
        return ShowcaseFraming.corners(footprint).maxOf { c ->
            val clip = Vector4f(c, 1f).mul(viewProjection)
            assertTrue(clip.w > 0f, "$c behind the camera")
            maxOf(abs(clip.x / clip.w), abs(clip.y / clip.w))
        }
    }

    @Test
    fun `the fitted distance puts the farthest corner at the screen fill edge`() {
        val footprints = listOf(
            Footprint(-7f, 7f, -6f, 6f),
            Footprint(-5f, 6f, -33.5f, 5f),
            Footprint(-21f, 21f, -8f, 10f),
            Footprint(30f, 31f, -2f, 40f),
        )
        footprints.forEach { fp ->
            val distance = ShowcaseFraming.distanceToFit(fp, pitch, fov)
            val label = "${fp.minX}..${fp.maxX} x ${fp.minZ}..${fp.maxZ}"
            assertEquals(ShowcaseFraming.SCREEN_FILL, farthestCornerOnScreen(fp, distance), 1e-3f, label)
        }
    }

    @Test
    fun `a deeper or wider footprint needs a farther camera`() {
        val base = ShowcaseFraming.distanceToFit(Footprint(-4f, 4f, -4f, 4f), pitch, fov)
        assertTrue(ShowcaseFraming.distanceToFit(Footprint(-4f, 4f, -20f, 4f), pitch, fov) > base)
        assertTrue(ShowcaseFraming.distanceToFit(Footprint(-20f, 4f, -4f, 4f), pitch, fov) > base)
    }

    @Test
    fun `the camera looks at the footprint's centre, not at the pad's`() {
        val lookAt = ShowcaseFraming.lookAt(Footprint(-5f, 6f, -33.5f, 5f))
        assertEquals(Vector3f(0.5f, ShowcaseFraming.LOOK_AT_HEIGHT, -14.25f), lookAt)
    }
}
