package com.pafoid.skate.editor.ui.windows.viewport

import com.pafoid.skate.engine.ecs.components.CameraComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Placing the wheel gizmo's "Front" label over the viewport image. */
class WorldLabelTest {
    /** At the origin looking down -Z, 90 degree vertical field of view, square image. */
    private val camera = CameraComponent().apply {
        view.identity()
        projection.setPerspective(Math.toRadians(90.0).toFloat(), 1f, 0.1f, 100f)
    }

    @Test
    fun APointStraightAhead_LandsOnTheImageCentre() {
        val at = WorldLabel.project(Vector3f(0f, 0f, -5f), camera, floatArrayOf(100f, 50f, 200f, 200f))
        assertEquals(200f, at!!.x, 1e-3f)
        assertEquals(150f, at.y, 1e-3f)
    }

    @Test
    fun UpAndRight_AreUpAndRightOnScreen() {
        val at = WorldLabel.project(Vector3f(2f, 2f, -5f), camera, floatArrayOf(0f, 0f, 200f, 200f))!!
        assertTrue(at.x > 100f && at.y < 100f, "at $at")
    }

    @Test
    fun PointsBehindTheCamera_OrOffTheImage_HaveNoLabel() {
        assertNull(WorldLabel.project(Vector3f(0f, 0f, 5f), camera, floatArrayOf(0f, 0f, 200f, 200f)))
        assertNull(WorldLabel.project(Vector3f(50f, 0f, -5f), camera, floatArrayOf(0f, 0f, 200f, 200f)))
        assertNull(WorldLabel.project(Vector3f(0f, 0f, -5f), camera, floatArrayOf(0f, 0f, 0f, 0f)))
    }
}
