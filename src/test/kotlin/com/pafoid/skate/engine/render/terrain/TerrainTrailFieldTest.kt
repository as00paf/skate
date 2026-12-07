package com.pafoid.skate.engine.render.terrain

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.TerrainSystem
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.terrain.deform.DeformationField
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.engine.terrain.surface.TrailStampKind
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import io.mockk.mockk
import io.mockk.verify
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** REN-61: the renderer creates the trail field only once trails exist, and uploads strips and tiles, not the field. */
class TerrainTrailFieldTest {
    private val device = FakeRhiDevice()
    @BeforeEach fun setUp() { RhiContext.device = device }
    @AfterEach fun tearDown() { RhiContext.device = null }

    private fun fieldTextures() = device.textures.filter { it.desc.format == PixelFormat.R8 && it.desc.width == DeformationField.DEFAULT_SIZE }

    @Test
    fun TheField_IsCreatedWithTheFirstTrail_AndOnlyChangesUpload() {
        val terrain = TerrainComponent(sizeMetres = 64f, chunkQuads = 32, recipe = TerrainPreset.FLAT.recipe())
        val scene = Scene("S").also { it.addChild(GameObject("Beach").addComponent(Transform()).addComponent(terrain)) }
        TerrainSystem(debounceSeconds = 0f).apply { init(scene) }.update(0f)
        val renderer = TerrainRenderer(device = { device })
        val draws = ArrayList<TerrainRenderer.Draw>().also { renderer.collect(scene, it) }
        renderer.sync(draws.single())

        renderer.updateTrails(draws, Vector3f())
        assertTrue(fieldTextures().isEmpty(), "no trails: no 4 MB field")

        terrain.runtime.trails.stamp(1f, 1f, 1f, 1f, 0.2f, 1f, TrailStampKind.FOOT, 0f) { _, _ -> SurfaceTypes.SNOW }
        renderer.updateTrails(draws, Vector3f())
        val field = fieldTextures().single()
        val first = field.regions.sumOf { it[2].toLong() * it[3] }
        assertEquals(DeformationField.DEFAULT_SIZE.toLong() * DeformationField.DEFAULT_SIZE, first, "the first frame fills the field")

        field.regions.clear()
        renderer.updateTrails(draws, Vector3f())
        assertTrue(field.regions.isEmpty(), "nothing changed, nothing uploads")
        terrain.runtime.trails.stamp(2f, 1f, 2f, 1f, 0.2f, 1f, TrailStampKind.FOOT, 0f) { _, _ -> SurfaceTypes.SNOW }
        renderer.updateTrails(draws, Vector3f(0.5f, 0f, 0f))
        val patched = field.regions.sumOf { it[2].toLong() * it[3] }
        assertTrue(patched in 1..(82L * 82), "one tile is patched: $patched texels")

        val shader = mockk<Shader>(relaxed = true)
        renderer.bindMaterials(shader, draws.single())
        val side = DeformationField.DEFAULT_SIZE * 0.05f
        verify { shader.uploadVec4f(Uniforms.TERRAIN_TRAIL_WINDOW, match<Vector4f> { kotlin.math.abs(it.z - side) < 1e-3f && it.w > 0f }) }
        renderer.destroy()
        assertTrue(field.closed)
    }
}
