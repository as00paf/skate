package com.pafoid.skate.engine.render.water

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.components.WaterMaterials
import com.pafoid.skate.engine.environment.OceanMask
import com.pafoid.skate.engine.render.fog.FogMath
import com.pafoid.skate.engine.render.fog.FogUniforms
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import io.mockk.mockk
import io.mockk.verify
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.exp
import com.pafoid.skate.engine.render.water.WaterSchema

/** REN-39 (REN-29 §6.6, task 12): which water the camera is in, and the fog every shader then gets. */
class UnderwaterViewTest {
    private val renderer = WaterRenderer()
    private val view = UnderwaterView(renderer)
    private val scene = Scene("S")

    @AfterEach fun tearDown() { FogUniforms.underwater = null }

    /** A calm 10 × 10 m pool at y = 2, 3 m deep, without waves. */
    private fun pool(x: Float = 0f, cuts: Boolean = true) = GameObject("Pool").apply {
        addComponent(Transform().apply { worldMatrix.translation(x, 2f, 0f) })
        addComponent(WaterComponent(sizeX = 10f, sizeZ = 10f, depth = 3f, material = WaterMaterials.POOL, cutsOcean = cuts).apply { waves.clear() })
    }.also { scene.addChild(it) }

    private fun ocean() = OceanComponent(seaLevel = 0f).apply { waves.clear() }.also { scene.addChild(GameObject("Ocean").addComponent(it)) }

    @Test
    fun boundedWater_UnderTheSurfaceAndAboveTheFloor() {
        val pool = pool()
        assertNull(view.update(scene, 0f, 2.5f, 0f, 0f, null, null), "above the surface")
        assertNull(view.update(scene, 0f, -1.5f, 0f, 0f, null, null), "below the floor")
        assertNull(view.update(scene, 6f, 1f, 0f, 0f, null, null), "beside the pool")
        val fog = checkNotNull(view.update(scene, 0f, 1f, 0f, 0f, null, null))
        assertSame(pool, view.source)
        assertEquals(2f, fog.surfaceY, 1e-5f)
        val pool2 = renderer.material(WaterMaterials.POOL)
        assertEquals(1f / pool2.param(WaterSchema.Param.ABSORPTION_DISTANCE)[0], fog.density, 1e-5f)
    }

    @Test
    fun theOcean_BelowItsSurfaceWhereTheMaskSaysSea_UnlessABoundedWaterCutsIt() {
        val ocean = ocean()
        assertNull(view.update(scene, 20f, 0.5f, 0f, 0f, null, null))
        assertNotNull(view.update(scene, 20f, -3f, 0f, 0f, null, null))
        assertSame(ocean.gameObject, view.source)

        // A dry inland basin: below sea level, but not sea
        ocean.runtime.useMask(OceanMask.build(10f, -10f, 5f, 5, 0f) { i, j -> if (i == 0 || j == 0 || i == 4 || j == 4) -10f else if (i == 2 && j == 2) -5f else 5f })
        ocean.runtime.refresh(ocean, null, null) // no terrain: the inputs did not change, so the mask stays
        assertNull(view.update(scene, 20f, -3f, 0f, 0f, null, null), "the basin is dry")
        assertNotNull(view.update(scene, 10f, -3f, -10f, 0f, null, null), "the sea at the border")

        // A pool that cuts the ocean: no ocean inside its rectangle, even under sea level
        ocean.runtime.useMask(null)
        pool(x = 40f)
        assertNull(view.update(scene, 40f, -2f, 0f, 0f, null, null), "under the pool's floor, inside its cut-out")
        pool(x = 60f, cuts = false)
        assertSame(ocean.gameObject, view.update(scene, 60f, -2f, 0f, 0f, null, null)?.let { view.source })
    }

    @Test
    fun theFogColour_IsTheDeepColourLitLikeTheWaterBody() {
        pool()
        val sun = DirectionalLightComponent().apply { direction.set(0f, -1f, 0f); color.set(1f, 1f, 1f); intensity = 2f }
        val lit = checkNotNull(view.update(scene, 0f, 1f, 0f, 0f, null, sun)).color.let(::Vector3f)
        val dark = checkNotNull(view.update(scene, 0f, 1f, 0f, 0f, null, null)).color.let(::Vector3f)
        assertEquals(0f, dark.length(), 1e-6f, "no ambient, no sun: black water")
        val deep = renderer.material(WaterMaterials.POOL).param(WaterSchema.Param.DEEP_COLOR)
        assertEquals(UnderwaterView.display(deep[2] * 2f), lit.z, 1e-5f)
        assertTrue(lit.z > lit.x, "pool water is blue")
    }

    @Test
    fun fogUniforms_UploadTheWaterFog_WhileUnderwater() {
        val shader = mockk<Shader>(relaxed = true)
        FogUniforms.underwater = FogUniforms.UnderwaterFog().apply { color.set(0.1f, 0.2f, 0.3f); density = 0.25f; surfaceY = 4f }
        FogUniforms.upload(shader, null)
        verify { shader.uploadInt(Uniforms.FOG_MODE, FogMath.UNDERWATER_MODE) }
        verify { shader.uploadVec3f(Uniforms.FOG_COLOR, Vector3f(0.1f, 0.2f, 0.3f)) }
        verify { shader.uploadFloat(Uniforms.FOG_DENSITY, 0.25f) }
        verify { shader.uploadFloat(Uniforms.FOG_HEIGHT, 4f) }
        FogUniforms.underwater = null
        FogUniforms.upload(shader, null)
        verify { shader.uploadInt(Uniforms.FOG_MODE, 0) }
    }

    @Test
    fun underwaterFog_CountsOnlyTheRayBelowTheSurface() {
        val camera = Vector3f(0f, -2f, 0f)
        // Straight ahead under water: plain exp over the whole distance
        assertEquals(1f - exp(-0.5f * 10f), FogMath.underwaterAmount(camera, Vector3f(10f, -2f, 0f), 0f, 0.5f), 1e-6f)
        // Up to a point 8 m above the surface: only the 2 m of water count
        assertEquals(1f - exp(-0.5f * 2f), FogMath.underwaterAmount(camera, Vector3f(0f, 8f, 0f), 0f, 0.5f), 1e-6f)
        // Slanted: the share of the ray below the surface
        val end = Vector3f(6f, 2f, 0f) // the ray crosses y = 0 halfway
        assertEquals(1f - exp(-0.5f * end.distance(camera) * 0.5f), FogMath.underwaterAmount(camera, end, 0f, 0.5f), 1e-6f)
    }
}
