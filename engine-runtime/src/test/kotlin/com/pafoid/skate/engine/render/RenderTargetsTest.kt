package com.pafoid.skate.engine.render

import com.pafoid.skate.engine.render.rhi.CompareFunc
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.Wrap
import com.pafoid.skate.engine.utils.EntityIdEncoder
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RenderTargetsTest {
    private val device = FakeRhiDevice()

    @Test
    fun FrameBuffer_SceneColorAndDepth_ResizesInPlace() {
        val fb = FrameBuffer(640, 360, device = { device })
        assertEquals(0, fb.getTextureId())
        fb.initialize()
        val target = device.targets.single()
        assertEquals(listOf(PixelFormat.RGBA8), target.desc.colors)
        assertEquals(PixelFormat.DEPTH32F, target.desc.depth)
        assertEquals(Filter.LINEAR, target.desc.colorSampler.minFilter)
        assertEquals(Filter.NEAREST, target.desc.depthSampler.minFilter)
        assertEquals(target.colorTexture().nativeHandle.toInt(), fb.getTextureId())

        fb.resize(640, 360)
        fb.resize(800, 600)
        assertSame(target, fb.target)
        assertEquals(800 to 600, target.width to target.height)
        assertEquals(800 to 600, fb.width to fb.height)
        assertEquals(listOf("resize ${target.name} 800x600"), device.events)

        fb.destroy()
        assertTrue(target.closed)
        assertEquals(0, fb.getTextureId())
    }

    @Test
    fun FrameBuffer_WithMsaa_ResolvesTheSceneOnce_AndLaterPassesDrawOverTheResult() {
        val device = FakeRhiDevice(maxSamples = 4)
        val fb = FrameBuffer(640, 360, device = { device }).apply { initialize() }
        val single = device.targets.single()
        assertSame(single, fb.sceneTarget)

        fb.setMsaaSamples(8)
        val samples = device.targets.last()
        assertEquals(4, samples.desc.msaaSamples, "capped at the device's maximum")
        assertSame(single, fb.target)
        assertTrue(device.events.none { it.startsWith("blit") }, "nothing was drawn")

        assertSame(samples, fb.sceneTarget)
        assertSame(single, fb.target)
        fb.getTextureId()
        assertSame(single, fb.target)
        val resolve = "blit ${samples.name} -> ${single.name} NEAREST COLOR_DEPTH"
        val blits = device.events.filter { it.startsWith("blit") }
        assertEquals(listOf(resolve), blits, "a second one would lose post-processing")

        fb.resize(800, 600)
        assertEquals(800 to 600, samples.width to samples.height)
        fb.setMsaaSamples(1)
        assertTrue(samples.closed)
        assertSame(single, fb.sceneTarget)
    }

    @Test
    fun ColorTarget_CreatedLazily_ClampedColorOnly() {
        val ct = ColorTarget(device = { device })
        assertEquals(0, ct.textureId)
        assertTrue(device.targets.isEmpty())

        ct.ensure(320, 200)
        ct.ensure(320, 200)
        val target = device.targets.single()
        assertNull(target.desc.depth)
        assertEquals(Wrap.CLAMP_TO_EDGE, target.desc.colorSampler.wrap)
        assertEquals(320, ct.width)

        ct.destroy()
        assertTrue(target.closed)
        assertEquals(0, ct.width)
    }

    @Test
    fun PickingTexture_ReadPixel_DecodesTheIdFromTheBytesOfOneRgba8Pixel() {
        val picking = PickingTexture(100, 50) { device }
        device.readbackValue = EntityIdEncoder.encode(70_000)

        assertEquals(70_000, picking.readPixel(7, 9))
        val name = device.targets.single().name
        assertEquals("read $name IntRect(x=7, y=9, width=1, height=1) RGBA8", device.events.last())
        assertEquals(listOf(PixelFormat.RGBA8), picking.target.desc.colors)
    }

    /** Ids from 2048 up were lost in a half-float target; 256 and up need the second byte. */
    @Test
    fun PickingTexture_Decode_SplitsTheEncodedIdAcrossRgbBytes_AndAClearedTexelIsNothing() {
        assertEquals(EntityIdEncoder.decode(EntityIdEncoder.NO_ENTITY), PickingTexture.decode(0, 0, 0))
        assertEquals(0, PickingTexture.decode(1, 0, 0))
        for (id in listOf(1, 254, 255, 256, 2047, 2048, 65_535, 65_536, 1_234_567, (1 shl 24) - 2)) {
            val encoded = EntityIdEncoder.encode(id).toInt()
            val decoded = PickingTexture.decode(encoded.toByte(), (encoded shr 8).toByte(), (encoded shr 16).toByte())
            assertEquals(id, decoded, "id $id")
        }
    }

    @Test
    fun ShadowMap_Ensure_ClampsToCapsAndReallocatesOnlyOnChange() {
        val map = ShadowMap { device }
        assertFalse(map.isInitialized())
        assertEquals(0, map.getDepthTextureId())

        assertTrue(map.ensure(8192, 400))
        val first = device.targets.single()
        assertEquals(device.caps.maxTextureSize, map.resolution)
        assertEquals(device.caps.maxArrayLayers, map.layers)
        assertTrue(first.desc.layered)
        assertTrue(first.desc.colors.isEmpty())
        assertEquals(CompareFunc.LESS_EQUAL, first.desc.depthSampler.compare)
        assertEquals(TextureType.TEXTURE_2D_ARRAY, first.depthTexture().orFail().desc.type)

        assertFalse(map.ensure(8192, 400))
        assertTrue(map.ensure(1024, 1))
        assertTrue(first.closed)
        val second = device.targets.last()
        assertEquals(TextureType.TEXTURE_2D_ARRAY, second.depthTexture().orFail().desc.type)
        assertEquals(second.depthTexture().orFail().nativeHandle.toInt(), map.getDepthTextureId())
    }
}
