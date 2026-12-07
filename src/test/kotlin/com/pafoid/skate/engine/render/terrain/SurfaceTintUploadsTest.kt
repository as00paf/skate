package com.pafoid.skate.engine.render.terrain

import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** REN-60: the surface debug view tints meshes by their material's surface and costs nothing while off. */
class SurfaceTintUploadsTest {
    private var on = false
    private val uploads = SurfaceTintUploads { on }
    private val out = Vector4f()
    private val shaderA = Any()
    private val shaderB = Any()

    @Test
    fun Off_UploadsNothing() {
        assertFalse(uploads.tint(shaderA, Material(surface = "sand"), out))
    }

    @Test
    fun On_TintsByTheMaterialsSurface_UnknownIdsAsConcrete() {
        on = true
        assertTrue(uploads.tint(shaderA, Material(surface = "sand"), out))
        val sand = SurfaceTypes.SAND
        assertEquals(Vector4f(sand.debugRed, sand.debugGreen, sand.debugBlue, SurfaceDebugView.MIX), out)

        assertTrue(uploads.tint(shaderA, Material(surface = "lava"), out))
        assertEquals(SurfaceTypes.CONCRETE.debugRed, out.x)
    }

    @Test
    fun TurnedOff_ResetsEachTintedShaderOnce() {
        on = true
        uploads.tint(shaderA, Material(), out)
        on = false
        assertTrue(uploads.tint(shaderA, Material(), out))
        assertEquals(Vector4f(0f), out)
        assertFalse(uploads.tint(shaderA, Material(), out), "already reset")
        assertFalse(uploads.tint(shaderB, Material(), out), "never tinted")
    }
}
