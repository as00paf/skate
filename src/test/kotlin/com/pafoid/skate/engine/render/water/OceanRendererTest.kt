package com.pafoid.skate.engine.render.water

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.environment.OceanMask
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.math.PI

/** REN-39 (REN-29 §6.7): the ocean's draws, culling, mask texture and cut-outs, without GL. */
class OceanRendererTest {
    private val device = FakeRhiDevice()
    private val shader = mockk<Shader>(relaxed = true)
    /** The renderer reuses one vector: copy each upload at call time (verify would only see the last value). */
    private val vec4s = ArrayList<Pair<String, Vector4f>>()
    private fun uploaded(name: String, v: Vector4f) = assertTrue(name to v in vec4s, "$name $v not in ${vec4s.filter { it.first == name }}")
    private val position = Vector3f(10f, 2f, -5f)
    private val camera = CameraComponent().apply {
        viewportWidth = 640; viewportHeight = 360
        projection.setPerspective(Math.toRadians(60.0).toFloat(), 16f / 9f, 0.1f, 1000f)
        view.setLookAt(position.x, position.y, position.z, position.x, 0f, position.z - 50f, 0f, 1f, 0f) // looking at −Z
    }
    private val renderer = OceanRenderer { device }

    @BeforeEach fun setUp() {
        RhiContext.device = device
        every { shader.uploadVec4f(any(), any()) } answers { vec4s += firstArg<String>() to Vector4f(secondArg<Vector4f>()) }
    }
    @AfterEach fun tearDown() { RhiContext.device = null }

    private fun draws() = device.events.filter { it.startsWith("drawIndexed") }

    @Test
    fun drawsTheVisibleQuadrantsOfEveryRing_ThenTheSkirt() {
        val ocean = OceanComponent()
        renderer.draw(shader, ocean, camera, position, 1f, emptyList())
        val draws = draws()
        assertEquals(renderer.drawsIssued, draws.size)
        assertTrue(draws.size <= OceanMeshBuilder.RINGS * 4 + 1, "$draws")
        assertTrue(renderer.quadrantsCulled > 0, "quadrants behind the camera are culled")
        assertEquals("drawIndexed 24 from 0 x1", draws.last(), "the skirt last")
        uploaded(Uniforms.OCEAN_RING, Vector4f(10f, -5f, 0.5f, 0f)) // ring 0 snapped to 1 m
        verify { shader.uploadFloat(Uniforms.OCEAN_SEA_LEVEL, 0f) }
        uploaded(Uniforms.OCEAN_MASK_AREA, Vector4f(0f, 0f, 0f, 0f)) // no mask: sea everywhere
        verify { shader.uploadInt(Uniforms.OCEAN_CUT_COUNT, 0) }
    }

    @Test
    fun theMaskTexture_IsUploadedOnlyWhenTheMaskChanges() {
        val ocean = OceanComponent(shoalingDepth = 4f)
        val mask = OceanMask.build(-40f, -40f, 8f, 11, 0f) { i, j -> if (i in 4..6 && j in 4..6) 5f else -2f }
        ocean.runtime.useMask(mask)
        repeat(3) { renderer.draw(shader, ocean, camera, position, it.toFloat(), emptyList()) }
        val texture = device.textures.single()
        assertEquals(11, texture.desc.width)
        assertEquals(listOf(0 to 0), texture.uploads, "level 0 allocated once (a region upload alone has no storage to write to)")
        assertEquals(1, texture.regions.size, "one upload for three frames")
        uploaded(Uniforms.OCEAN_MASK_AREA, Vector4f(-44f, -44f, 1f / 88f, 1f / 88f))
        verify { shader.uploadInt(Uniforms.OCEAN_MASK, Uniforms.OCEAN_MASK_UNIT) }

        ocean.shoalingDepth = 8f // the shoaling factor is in the texels
        renderer.draw(shader, ocean, camera, position, 4f, emptyList())
        assertEquals(2, texture.regions.size)

        ocean.runtime.useMask(null) // terrain removed: sea everywhere, texture freed
        renderer.draw(shader, ocean, camera, position, 5f, emptyList())
        assertTrue(texture.closed)
    }

    @Test
    fun boundedWatersWithCutsOcean_BecomeCutOuts() {
        fun water(x: Float, cuts: Boolean, yawDeg: Float = 0f) = WaterRenderer.Draw(
            GameObject("W"), WaterComponent(sizeX = 10f, sizeZ = 4f, cutsOcean = cuts),
            Transform().apply { worldMatrix.translation(x, 1f, 3f).rotateY(Math.toRadians(yawDeg.toDouble()).toFloat()) },
        )
        val cuts = OceanRenderer.cutsOf(listOf(water(5f, true, 90f), water(9f, false)) + List(10) { water(it.toFloat(), true) }, ArrayList())
        assertEquals(OceanRenderer.MAX_CUTS, cuts.size)
        assertEquals(5f, cuts[0].centerX); assertEquals(3f, cuts[0].centerZ)
        assertEquals(5f, cuts[0].halfX); assertEquals(2f, cuts[0].halfZ)
        assertEquals((PI / 2).toFloat(), cuts[0].yaw, 1e-4f)
        assertTrue(cuts.none { it.centerX == 9f }, "no cut-out without cutsOcean")

        renderer.draw(shader, OceanComponent(), camera, position, 0f, cuts)
        verify { shader.uploadInt(Uniforms.OCEAN_CUT_COUNT, 8) }
        uploaded(Uniforms.OCEAN_CUT_A[0], Vector4f(5f, 3f, 5f, 2f))
    }

    @Test
    fun surf_StartsAt1_28TimesTheWaveHeight_AndACalmSeaHasNone() {
        assertEquals(1.28f * 2f * 0.99f, OceanRenderer.breakingDepth(0.99f), 1e-5f)
        assertEquals(0f, OceanRenderer.breakingDepth(0f))
        assertEquals(0f, OceanRenderer.breakingDepth(-1f))
        val ocean = OceanComponent().apply { shoalingDepth = 6f }
        renderer.draw(shader, ocean, camera, position, 0f, emptyList())
        verify { shader.uploadFloat(Uniforms.OCEAN_SHOALING, 6f) }
        verify { shader.uploadFloat(Uniforms.OCEAN_BREAK_DEPTH, OceanRenderer.breakingDepth(ocean.runtime.waves.totalAmplitude)) }
    }

    @Test
    fun aHighCamera_DrawsFewerRings() {
        renderer.draw(shader, OceanComponent(), camera, Vector3f(0f, 3000f, 0f), 0f, emptyList())
        assertEquals(listOf(16f, 32f, 64f), (0 until renderer.lastPlacement.count).map { renderer.lastPlacement.rings[it].quadSize }, "quads under 15 m skipped at 3 km")
    }
}
