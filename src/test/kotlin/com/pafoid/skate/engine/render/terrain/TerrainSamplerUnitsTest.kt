package com.pafoid.skate.engine.render.terrain

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.TerrainSystem
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import io.mockk.every
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * REN-55: the terrain colour program's samplers never share a texture unit with a sampler of another type. uMacro
 * (sampler2D) sat on unit 0 with uSplat0 (sampler2DArray): the program failed validation and strict drivers dropped
 * every chunk draw, so the showcase mound cast a shadow (sampler-free variant) but was invisible.
 */
class TerrainSamplerUnitsTest {
    private val device = FakeRhiDevice()
    @BeforeEach fun setUp() { RhiContext.device = device }
    @AfterEach fun tearDown() { RhiContext.device = null }

    /** The sampler uniforms of terrain.glsl (and lighting.glsl) by GLSL type. */
    private val arrays = listOf(Uniforms.TERRAIN_SPLAT_0, Uniforms.TERRAIN_SPLAT_1, Uniforms.TERRAIN_ALBEDO, Uniforms.TERRAIN_NORMAL, Uniforms.TERRAIN_ORM)
    private val shadows = listOf(Uniforms.CASCADE_SHADOW_MAP, Uniforms.LOCAL_SHADOW_MAP)
    private val planar = listOf(Uniforms.TERRAIN_MACRO, Uniforms.TERRAIN_TRAIL_FIELD, Uniforms.ENV_PREFILTERED, Uniforms.ENV_SKY, Uniforms.ENV_BRDF_LUT)

    private fun recordingShader(into: MutableMap<String, Int>): Shader = mockk<Shader>(relaxed = true).also { s ->
        every { s.uploadInt(any(), any()) } answers { into[firstArg()] = secondArg() }
    }

    private fun terrain(streaming: TerrainStreaming): Pair<Scene, TerrainComponent> {
        val t = TerrainComponent(sizeMetres = 512f, chunkQuads = 32, recipe = TerrainPreset.ROLLING_HILLS.recipe(), streaming = streaming)
        val scene = Scene("S").also { it.addChild(GameObject("World").addComponent(Transform()).addComponent(t)) }
        TerrainSystem(debounceSeconds = 0f).apply { init(scene) }.update(0f)
        if (streaming == TerrainStreaming.ON) t.runtime.awaitOverview()
        return scene to t
    }

    private fun draw(renderer: TerrainRenderer, scene: Scene) = ArrayList<TerrainRenderer.Draw>().also { renderer.collect(scene, it) }.single()

    private fun assertNoUnitHoldsTwoTypes(units: Map<String, Int>) {
        val byType = listOf(arrays, shadows, planar).map { names -> names.mapNotNull { units[it] }.toSet() }
        for (i in byType.indices) for (j in i + 1 until byType.size) {
            assertTrue(byType[i].intersect(byType[j]).isEmpty(), "units shared across sampler types: $units")
        }
    }

    @Test
    fun DetailChunks_PointTheMacroSamplerOffTheSplatUnits() {
        val (scene, _) = terrain(TerrainStreaming.OFF)
        val renderer = TerrainRenderer(device = { device })
        val d = draw(renderer, scene)
        renderer.sync(d)
        val units = HashMap<String, Int>()
        renderer.bindMaterials(recordingShader(units), d)
        assertEquals(TerrainRenderer.UNIT_MACRO, units[Uniforms.TERRAIN_MACRO])
        assertTrue(arrays.all { it in units }, "every array sampler gets a unit: $units")
        assertNoUnitHoldsTwoTypes(units + shadowAndIblUnits())
        renderer.destroy()
    }

    @Test
    fun FarField_BindsTheMacroMapOnItsOwnUnit() {
        val (scene, _) = terrain(TerrainStreaming.ON)
        val renderer = TerrainRenderer(device = { device })
        val d = draw(renderer, scene)
        renderer.sync(d)
        renderer.setFrustum(Matrix4f().ortho(-1000f, 1000f, -1000f, 1000f, -5000f, 5000f).lookAt(0f, 100f, 0f, 0f, 0f, 0f, 0f, 0f, -1f))
        val units = HashMap<String, Int>()
        val shader = recordingShader(units)
        renderer.bindMaterials(shader, d)
        renderer.drawFarField(shader, d, Vector3f(), 4000f, colour = true)
        assertEquals(TerrainRenderer.UNIT_MACRO, units[Uniforms.TERRAIN_MACRO])
        assertNoUnitHoldsTwoTypes(units + shadowAndIblUnits())
        renderer.destroy()
    }

    @Test
    fun MacroUnit_IsClearOfEveryOtherTerrainSamplerUnit() {
        val others = setOf(TerrainRenderer.UNIT_SPLAT_0, TerrainRenderer.UNIT_SPLAT_1, TerrainRenderer.UNIT_ALBEDO,
            TerrainRenderer.UNIT_NORMAL, TerrainRenderer.UNIT_ORM, Uniforms.SHADOW_TEXTURE_UNIT, Uniforms.LOCAL_SHADOW_TEXTURE_UNIT)
        assertTrue(TerrainRenderer.UNIT_MACRO !in others)
        // GL 3.3 guarantees 16 fragment texture units
        assertTrue(TerrainRenderer.UNIT_MACRO in 0..15)
    }

    @Test
    fun TrailUnit_HasAUnitOfItsOwn_AndIsBoundEvenWithoutTrails() {
        val all = listOf(TerrainRenderer.UNIT_SPLAT_0, TerrainRenderer.UNIT_SPLAT_1, TerrainRenderer.UNIT_ALBEDO, TerrainRenderer.UNIT_NORMAL,
            TerrainRenderer.UNIT_ORM, TerrainRenderer.UNIT_MACRO, Uniforms.SHADOW_TEXTURE_UNIT, Uniforms.LOCAL_SHADOW_TEXTURE_UNIT) + shadowAndIblUnits().values
        assertTrue(TerrainRenderer.UNIT_TRAIL !in all && TerrainRenderer.UNIT_TRAIL in 0..15)

        val (scene, _) = terrain(TerrainStreaming.OFF)
        val renderer = TerrainRenderer(device = { device })
        val d = draw(renderer, scene)
        renderer.sync(d)
        val units = HashMap<String, Int>()
        renderer.bindMaterials(recordingShader(units), d)
        assertEquals(TerrainRenderer.UNIT_TRAIL, units[Uniforms.TERRAIN_TRAIL_FIELD])
        assertTrue(device.events.any { it.startsWith("texture ${TerrainRenderer.UNIT_TRAIL} ") && !it.endsWith("null") }, "a texture is bound on the trail unit")
        renderer.destroy()
    }

    /** What LightingUniformsLoader and EnvironmentProbe give every lit program, IBL on or off. */
    private fun shadowAndIblUnits(): Map<String, Int> {
        val units = HashMap<String, Int>()
        val shader = recordingShader(units)
        com.pafoid.skate.engine.render.lighting.EnvironmentProbe.uploadSamplerUnits(shader)
        units[Uniforms.CASCADE_SHADOW_MAP] = Uniforms.SHADOW_TEXTURE_UNIT
        units[Uniforms.LOCAL_SHADOW_MAP] = Uniforms.LOCAL_SHADOW_TEXTURE_UNIT
        return units
    }
}
