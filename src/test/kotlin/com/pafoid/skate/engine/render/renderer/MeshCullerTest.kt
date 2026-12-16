package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.MeshPart
import org.joml.Matrix4f
import org.joml.Vector3f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MeshCullerTest {
    /** A unit cube around the origin. */
    private val cube = `3dModel`(
        mesh = listOf(MeshPart(vertices = floatArrayOf(-0.5f, -0.5f, -0.5f, 0.5f, 0.5f, 0.5f))),
    )

    /** At the origin looking down -Z, 60° field of view, 0.1 to 100 m. */
    private fun culler() = MeshCuller().apply {
        begin(
            Matrix4f().perspective(Math.toRadians(60.0).toFloat(), 16f / 9f, 0.1f, 100f),
            Matrix4f().lookAt(Vector3f(0f, 0f, 0f), Vector3f(0f, 0f, -1f), Vector3f(0f, 1f, 0f)),
        )
    }

    private fun at(x: Float, y: Float, z: Float, scale: Float = 1f) = Matrix4f().translate(x, y, z).scale(scale)

    @Test
    fun `a mesh in front of the camera is drawn`() {
        val culler = culler()
        assertTrue(culler.isVisible(cube, at(0f, 0f, -10f), skinned = false))
        assertEquals(0, culler.culled)
    }

    @Test
    fun `a mesh behind the camera, beside the view or past the far plane is culled and counted`() {
        val culler = culler()
        assertFalse(culler.isVisible(cube, at(0f, 0f, 10f), skinned = false))
        assertFalse(culler.isVisible(cube, at(50f, 0f, -10f), skinned = false))
        assertFalse(culler.isVisible(cube, at(0f, 0f, -150f), skinned = false))
        assertEquals(3, culler.culled)
    }

    @Test
    fun `a mesh straddling the frustum edge is drawn`() {
        // At 10 m the half-width is ~10.3 m; the cube's sphere (radius ~0.87) reaches across it
        assertTrue(culler().isVisible(cube, at(10.8f, 0f, -10f), skinned = false))
    }

    @Test
    fun `the world scale grows the bounding sphere`() {
        assertFalse(culler().isVisible(cube, at(14f, 0f, -10f), skinned = false))
        assertTrue(culler().isVisible(cube, at(14f, 0f, -10f, scale = 10f), skinned = false))
    }

    @Test
    fun `skinned meshes, meshes without bounds and a disabled culler always draw`() {
        val behind = at(0f, 0f, 10f)
        val culler = culler()
        assertTrue(culler.isVisible(cube, behind, skinned = true))
        assertTrue(culler.isVisible(`3dModel`(mesh = listOf(MeshPart())), behind, skinned = false))
        assertTrue(culler.isVisible(null, behind, skinned = false))
        culler.enabled = false
        assertTrue(culler.isVisible(cube, behind, skinned = false))
        assertEquals(0, culler.culled)
    }

    @Test
    fun `begin resets the count`() {
        val culler = culler()
        culler.isVisible(cube, at(0f, 0f, 10f), skinned = false)
        culler.begin(Matrix4f().perspective(1f, 1f, 0.1f, 100f), Matrix4f())
        assertEquals(0, culler.culled)
    }
}
