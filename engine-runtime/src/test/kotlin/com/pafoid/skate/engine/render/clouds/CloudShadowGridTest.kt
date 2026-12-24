package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import io.mockk.mockk
import io.mockk.verify
import org.joml.Vector2f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class CloudShadowGridTest {
    private val sun = Vector3f(0.6f, 0.8f, 0f)

    private fun grid(eye: Vector3f, wind: Vector2f = Vector2f(), toSun: Vector3f = sun) =
        CloudShadowGrid().apply { fit(eye, toSun, 1500f, wind) }

    private fun assertWholeTexels(metres: Float) {
        val texels = metres / CloudShadowGrid.TEXEL
        assertEquals(Math.round(texels).toFloat(), texels, 1e-3f)
    }

    @Test
    fun TheMap_IsAroundThePointTheCamerasSunlightPasses() {
        val map = grid(Vector3f(100f, 500f, -40f))
        val centre = map.origin.x + CloudShadowGrid.SIDE / 2
        assertTrue(abs(centre - (100f + 0.75f * 1000f)) <= CloudShadowGrid.TEXEL)
        assertTrue(abs(map.origin.y + CloudShadowGrid.SIDE / 2 + 40f) <= CloudShadowGrid.TEXEL)
    }

    @Test
    fun ItsTexels_KeepTheirPlacesOnTheClouds_WhenTheCameraOrTheWindMoves() {
        val still = grid(Vector3f(0f, 2f, 0f))
        for (step in 1..20) {
            val moved = grid(Vector3f(step * 13.7f, 2f + step, step * -5.1f), Vector2f(step * 9.3f, step * 2.2f))
            assertWholeTexels(moved.origin.x - still.origin.x)
            assertWholeTexels(moved.origin.y - still.origin.y)
        }
        assertNotEquals(still.origin, grid(Vector3f(500f, 2f, 0f)).origin)
    }

    @Test
    fun WithoutAShadow_TheShadersGetStrengthZero() {
        val shader = mockk<Shader>(relaxed = true)
        CloudShadow.upload(shader, null)
        verify { shader.uploadVec4f(Uniforms.CLOUD_SHADOW_SLANT, match { it.w == 0f }) }
    }

    @Test
    fun ALowSun_CastsNoShadowFromFartherThanTheMap_AndNoneAtNight() {
        val low = grid(Vector3f(), toSun = Vector3f(1f, 0.02f, 0f).normalize())
        assertTrue(low.slant.x * 1500f <= CloudShadowGrid.SIDE, "slant ${low.slant.x}")
        assertTrue(low.daylight in 0.001f..0.1f, "daylight ${low.daylight}")
        assertEquals(0f, grid(Vector3f(), toSun = Vector3f(1f, -0.1f, 0f).normalize()).daylight)
        assertEquals(1f, grid(Vector3f()).daylight)
    }
}
