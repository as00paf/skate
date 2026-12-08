package com.pafoid.skate.engine.render.terrain

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.engine.terrain.surface.TrailStampKind
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** REN-63: deep trails under the camera bring in the trail patch; LOD 0 chunks sink; shallow ones stay shading-only. */
class TerrainTrailPatchTest {
    private val device = FakeRhiDevice()
    @BeforeEach fun setUp() { RhiContext.device = device }
    @AfterEach fun tearDown() { RhiContext.device = null; TerrainDebug.trailGeometry = true }

    private val shader = mockk<Shader>(relaxed = true)

    private inner class Rig {
        val terrain = TerrainComponent(sizeMetres = 128f, chunkQuads = 32, recipe = TerrainPreset.FLAT.recipe())
        val scene = Scene("S").also { it.addChild(GameObject("Field").addComponent(Transform()).addComponent(terrain)) }
        val renderer = TerrainRenderer(device = { device })
        val draws = ArrayList<TerrainRenderer.Draw>()

        init {
            terrain.runtime.ensureBuilt(terrain.key(1L), parallel = false)
            renderer.collect(scene, draws)
            renderer.setFrustum(Matrix4f().ortho(-200f, 200f, -200f, 200f, -500f, 500f).lookAt(0f, 100f, 0f, 0f, 0f, 0f, 0f, 0f, -1f))
        }

        fun press(surface: SurfaceType) =
            terrain.runtime.trails.stamp(-2f, 1f, 3f, 1.5f, 0.15f, 1f, TrailStampKind.WHEEL, 0f) { _, _ -> surface }

        fun frame(camera: Vector3f = Vector3f(0f, 2f, 0f)) {
            val chunks = renderer.sync(draws.single())
            renderer.updateTrails(draws, camera)
            renderer.resetCounters()
            renderer.drawChunks(shader, draws.single(), chunks, camera, 1000f)
        }
    }

    @Test
    fun DeepSnowTrails_DrawThePatch_OverTheChunksUnderIt() {
        val rig = Rig()
        rig.frame()
        assertEquals(0, rig.renderer.patchPiecesDrawn, "no trails, no patch")

        rig.press(SurfaceTypes.SNOW)
        rig.frame()
        // A 32 m square around the origin over 32 m chunks: 4 pieces
        assertEquals(4, rig.renderer.patchPiecesDrawn)
        verify { shader.uploadInt(Uniforms.TERRAIN_TRAIL_PATCH_MODE, 1) }
        verify { shader.uploadVec4f(Uniforms.TERRAIN_TRAIL_PATCH, match<Vector4f> { it.x == -16f && it.z == 16f }) }
        verify { shader.uploadInt(Uniforms.TERRAIN_TRAIL_DISPLACE, 1) }

        // Rebuilt only when the camera crosses a 2 m step
        val vertexUpdates = device.events.count { it.startsWith("update") }
        rig.frame(Vector3f(1f, 2f, 1f))
        assertEquals(vertexUpdates, device.events.count { it.startsWith("update") }, "same square: no rebuild")
        rig.frame(Vector3f(2.5f, 2f, 0f))
        assertTrue(device.events.count { it.startsWith("update") } > vertexUpdates, "moved a step: rebuilt")
    }

    @Test
    fun ShallowSand_StaysShadingOnly_AndTheSwitchTurnsGeometryOff() {
        val rig = Rig()
        rig.press(SurfaceTypes.SAND)
        rig.frame()
        assertEquals(0, rig.renderer.patchPiecesDrawn, "sand sinks 4 cm: parallax is enough")

        val snow = Rig()
        snow.press(SurfaceTypes.SNOW)
        TerrainDebug.trailGeometry = false
        clearMocks(shader, answers = false)
        snow.frame()
        assertEquals(0, snow.renderer.patchPiecesDrawn)
        verify(exactly = 0) { shader.uploadInt(Uniforms.TERRAIN_TRAIL_DISPLACE, 1) }
    }
}
