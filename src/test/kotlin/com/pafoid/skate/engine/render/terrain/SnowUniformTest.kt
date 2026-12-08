package com.pafoid.skate.engine.render.terrain

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.TerrainSystem
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector4f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** REN-65: the terrain material uploads the snow cover, the terrain's height scale and its snow layer. */
class SnowUniformTest {
    private val device = FakeRhiDevice()
    @BeforeEach fun setUp() { RhiContext.device = device }
    @AfterEach fun tearDown() { RhiContext.device = null }

    @Test
    fun bindMaterials_UploadsTheSnowCover() {
        val terrain = TerrainComponent(sizeMetres = 64f, chunkQuads = 32, recipe = TerrainPreset.FLAT.recipe(), heightScaleMetres = 40f)
        val scene = Scene("S").also { it.addChild(GameObject("Hills").addComponent(Transform()).addComponent(terrain)) }
        TerrainSystem(debounceSeconds = 0f).apply { init(scene) }.update(0f)
        val renderer = TerrainRenderer(device = { device })
        val draw = ArrayList<TerrainRenderer.Draw>().also { renderer.collect(scene, it) }.single()
        renderer.sync(draw)
        val shader = mockk<Shader>(relaxed = true)
        val snow = ArrayList<Vector4f>()
        every { shader.uploadVec4f(Uniforms.TERRAIN_SNOW, any()) } answers { snow += Vector4f(secondArg<Vector4f>()) }

        renderer.bindMaterials(shader, draw)
        assertEquals(Vector4f(0f, 40f, -1f, 0f), snow.last(), "no cover")

        renderer.snowCover = 0.6f
        renderer.bindMaterials(shader, draw)
        assertEquals(Vector4f(0.6f, 40f, 3f, 0f), snow.last(), "the default layer set's snow is layer 3")

        terrain.layers[3] = terrain.layers[3].copy(surface = "rock")
        renderer.bindMaterials(shader, draw)
        assertEquals(-1f, snow.last().z, "no snow layer: the shader uses plain snow")
    }
}
