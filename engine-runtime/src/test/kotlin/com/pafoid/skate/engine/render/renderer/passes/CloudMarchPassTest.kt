package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.render.FrameBuffer
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.render.clouds.CloudQuality
import com.pafoid.skate.engine.render.clouds.CloudTextures
import com.pafoid.skate.engine.render.clouds.CloudTier
import com.pafoid.skate.engine.render.clouds.CloudView
import com.pafoid.skate.engine.render.clouds.CloudVolumeTextures
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiCommandList
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CloudMarchPassTest {
    private val cmd = mockk<RhiCommandList>(relaxed = true)
    private var texture3D = true
    private var draws = 0
    private val device = mockk<RhiDevice>(relaxed = true).also {
        every { it.commandList() } returns cmd
        every { it.caps.texture3D } answers { texture3D }
        every { it.createRenderTarget(any()) } answers { target(firstArg()) }
        every { cmd.draw(any(), any(), any()) } answers { draws++ }
    }
    private var volumeReady = true
    private val textures = mockk<CloudTextures>(relaxed = true).also { every { it.request(any()) } returns true }
    private val volume = mockk<CloudVolumeTextures>(relaxed = true).also {
        every { it.request(any()) } answers { volumeReady }
    }
    private var camera = CameraComponent()
    private val eye = Transform()
    private val cameras = mockk<CameraManager>(relaxed = true) {
        every { this@mockk.camera } answers { this@CloudMarchPassTest.camera }
        every { transform } returns eye
    }
    private val screen = mockk<FrameBuffer>(relaxed = true).also {
        every { it.width } returns 1281
        every { it.height } returns 719
    }
    private val view = CloudView(screen, cameras)
    private val march = CloudMarchPass(
        { mockk(relaxed = true) }, { mockk(relaxed = true) }, view, textures, volume,
    ) { device }.apply { graphics = { PostProcessQuality.HIGH } }
    private val composite = CloudCompositePass(
        { mockk(relaxed = true) }, view,
        textures = textures, march = march, layerShader = { mockk(relaxed = true) }, device = { device },
    ).apply { graphics = { PostProcessQuality.HIGH } }

    private fun target(desc: RenderTargetDesc) = mockk<RhiRenderTarget>(relaxed = true).also {
        every { it.width } returns desc.width
        every { it.height } returns desc.height
    }

    private fun marchesOf(body: () -> Unit): Int {
        draws = 0
        body()
        return draws / DRAWS_PER_MARCH
    }

    private fun sceneWith(quality: CloudQuality) =
        Scene().also { it.addComponent(CloudLayerComponent(quality = quality)) }

    private fun frame(quality: CloudQuality = CloudQuality.AUTO) = sceneWith(quality).let {
        march.execute(it)
        composite.execute(it)
    }

    @Test
    fun Volumetric_MarchesAtHalfResolution_ThenComposites() {
        frame()
        assertEquals(CloudTier.VOLUMETRIC, composite.tier)
        assertTrue(composite.drew)
        verify { device.createRenderTarget(match { it.width == 641 && it.height == 360 && it.colors.size == 2 }) }
        verify { device.createRenderTarget(match { it.width == 321 && it.height == 180 }) }
    }

    @Test
    fun ACut_FillsEveryTexelAtOnce_AndAStillViewMarchesAQuarterOfThem() {
        val scene = sceneWith(CloudQuality.AUTO)
        assertEquals(4, marchesOf { march.execute(scene) }, "the first frame")
        assertEquals(1, marchesOf { march.execute(scene) })
        eye.worldMatrix.translation(1f, 0f, 0f)
        assertEquals(1, marchesOf { march.execute(scene) }, "a camera that moves")
        eye.worldMatrix.translation(200f, 0f, 0f)
        assertEquals(4, marchesOf { march.execute(scene) }, "a camera that jumps")
    }

    @Test
    fun TwoCamerasTakingTurns_KeepTheirOwnHistory() {
        val scene = sceneWith(CloudQuality.AUTO)
        val views = listOf(camera, CameraComponent())
        fun draw(view: CameraComponent): RhiRenderTarget? {
            camera = view
            march.execute(scene)
            return march.takeLayer()
        }
        val first = views.map(::draw)
        assertNotEquals(first[0], first[1])
        repeat(3) { assertEquals(2, marchesOf { views.forEach(::draw) }) }
        camera = CameraComponent()
        march.execute(scene)
        assertEquals(1, marchesOf { draw(views[1]) }, "the last two cameras are kept")
        assertEquals(4, marchesOf { draw(views[0]) })
    }

    @Test
    fun Settled_StartsEveryFrameOver() {
        march.settled = true
        val scene = sceneWith(CloudQuality.AUTO)
        assertEquals(32, marchesOf { march.execute(scene) })
        assertEquals(32, marchesOf { march.execute(scene) })
    }

    @Test
    fun Without3DTextures_OrWithTheMarchTurnedOff_TheFlatLayerDraws() {
        texture3D = false
        frame(CloudQuality.VOLUMETRIC)
        assertEquals(CloudTier.FLAT, composite.tier)
        assertNull(march.target)
        texture3D = true
        march.isEnabled = false
        frame(CloudQuality.VOLUMETRIC)
        assertEquals(CloudTier.FLAT, composite.tier)
        assertTrue(composite.drew)
        verify(exactly = 0) { volume.request(any()) }
    }

    @Test
    fun ALayer_IsCompositedOnlyInTheFrameThatMarchedIt() {
        march.execute(sceneWith(CloudQuality.AUTO))
        assertNotNull(march.takeLayer())
        assertNull(march.takeLayer())
        volumeReady = false
        march.execute(sceneWith(CloudQuality.AUTO))
        assertNull(march.takeLayer(), "noise for a new device is still generating")
    }
}

private const val DRAWS_PER_MARCH = 2
