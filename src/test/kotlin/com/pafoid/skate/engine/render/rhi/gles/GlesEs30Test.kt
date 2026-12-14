package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.PickingTexture
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.ShaderDesc
import com.pafoid.skate.engine.utils.EntityIdEncoder
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class GlesEs30Test {
    @AfterEach
    fun tearDown() {
        RhiContext.device = null
    }

    private fun es30(vararg extensions: String) = FakeGlesApi(version = "OpenGL ES 3.0 Fake", extensions = extensions.toList())

    private fun colorFormat(api: FakeGlesApi, format: PixelFormat): Int {
        val device = GlesDevice.create(api)
        val target = device.createRenderTarget(RenderTargetDesc(4, 4, colors = listOf(format), depth = null))
        return api.internalFormats.getValue(listOf(target.colorTexture().nativeHandle.toInt(), 0))
    }

    @Test
    fun Es30Context_TakesThe30Path_AndTranslatesShadersTo300Es() {
        val api = es30()
        val device = GlesDevice.create(api)
        assertFalse(device.features.es32)
        assertEquals(GlesDevice.BACKEND_ES30, device.caps.backend)
        device.createShader(ShaderDesc("s", SOURCE, SOURCE))
        assertTrue(api.sources.values.isNotEmpty() && api.sources.values.all { it.startsWith(GlslToGles.VERSION_300) }, api.sources.values.toString())
    }

    @Test
    fun Es30Context_WithoutKhrDebug_ProbesAstcWithoutTouchingDebugOutput() {
        val api = es30()
        val device = GlesDevice.create(api)
        assertTrue(device.features.astc, "ASTC is listed and accepted: ${device.features}")
        assertFalse(api.calls.any { it == "isEnabled ${Gles.DEBUG_OUTPUT}" }, "GL_DEBUG_OUTPUT is an unknown enum on this context")
    }

    @Test
    fun ForceEs30_OnAnEs32Context_TakesThe30Path() {
        val api = FakeGlesApi()
        val device = GlesDevice.create(api, forceEs30 = true)
        assertFalse(device.features.es32)
        assertFalse(device.features.colorBufferFloat)
        assertEquals(GlesDevice.BACKEND_ES30, device.caps.backend)
        device.createShader(ShaderDesc("s", SOURCE, SOURCE))
        assertTrue(api.sources.values.all { it.startsWith(GlslToGles.VERSION_300) })
    }

    @Test
    fun Es32Context_KeepsTheFullPath() {
        val api = FakeGlesApi()
        val device = GlesDevice.create(api)
        assertTrue(device.features.es32 && device.features.colorBufferFloat)
        device.createShader(ShaderDesc("s", SOURCE, SOURCE))
        assertTrue(api.sources.values.all { it.startsWith(GlslToGles.VERSION) })
        assertEquals(Gles.RGBA16F, colorFormat(FakeGlesApi(), PixelFormat.RGBA16F))
        assertEquals(Gles.RGBA32F, colorFormat(FakeGlesApi(), PixelFormat.RGB32F))
    }

    @Test
    fun Rgba16fTarget_FallsBackByExtension() {
        assertEquals(Gles.RGBA16F, colorFormat(es30(GlesFeatures.COLOR_BUFFER_FLOAT), PixelFormat.RGBA16F))
        assertEquals(Gles.RGBA16F, colorFormat(es30(GlesFeatures.COLOR_BUFFER_HALF_FLOAT), PixelFormat.RGBA16F))
        assertEquals(Gles.R11F_G11F_B10F, colorFormat(es30(GlesFeatures.PACKED_FLOAT_TARGET), PixelFormat.RGBA16F))
        assertEquals(Gles.RGBA8, colorFormat(es30(), PixelFormat.RGBA16F))
    }

    @Test
    fun Rgb32fTarget_FallsBackByExtension_ToRgba8WithoutAFloatColorBuffer() {
        assertEquals(Gles.RGBA32F, colorFormat(es30(GlesFeatures.COLOR_BUFFER_FLOAT), PixelFormat.RGB32F))
        assertEquals(Gles.RGBA16F, colorFormat(es30(GlesFeatures.COLOR_BUFFER_HALF_FLOAT), PixelFormat.RGB32F))
        assertEquals(Gles.RGBA8, colorFormat(es30(), PixelFormat.RGB32F))
    }

    @Test
    fun Rgba16fTargetStoredAsRgba8_ReadsBackAsFloats() {
        val api = es30()
        val device = GlesDevice.create(api)
        val target = device.createRenderTarget(RenderTargetDesc(2, 1, colors = listOf(PixelFormat.RGBA16F), depth = null))
        api.framebufferBytes = byteArrayOf(0, 51, -1, -128, 255.toByte(), 0, 102, 0)
        val out = ByteBuffer.allocateDirect(2 * 16).order(ByteOrder.nativeOrder())
        device.readPixels(target, 0, IntRect(0, 0, 2, 1), PixelFormat.RGBA16F, out)
        assertEquals(Gles.RGBA to Gles.UNSIGNED_BYTE, api.lastRead)
        val floats = FloatArray(8) { out.getFloat(it * 4) }
        val expected = floatArrayOf(0f, 0.2f, 1f, 128 / 255f, 1f, 0f, 0.4f, 0f)
        for (i in expected.indices) assertEquals(expected[i], floats[i], 1e-6f, "channel $i")
    }

    @Test
    fun Rgba16fTarget_WithAFloatColorBuffer_ReadsFloats() {
        val api = es30(GlesFeatures.COLOR_BUFFER_FLOAT)
        val device = GlesDevice.create(api)
        val target = device.createRenderTarget(RenderTargetDesc(1, 1, colors = listOf(PixelFormat.RGBA16F), depth = null))
        device.readPixels(target, 0, IntRect(0, 0, 1, 1), PixelFormat.RGBA16F, ByteBuffer.allocateDirect(16))
        assertEquals(Gles.RGBA to Gles.FLOAT, api.lastRead)
    }

    @Test
    fun PickingTarget_WithoutAFloatColorBuffer_IsRgba8_AndReadsBackTheExactEntity() {
        val api = es30()
        val device = GlesDevice.create(api)
        assertFalse(device.features.colorBufferFloat || device.features.colorBufferHalfFloat || device.features.packedFloatTarget)
        val picking = PickingTexture(4, 4) { device }
        assertEquals(Gles.RGBA8, api.internalFormats.getValue(listOf(picking.target.colorTexture().nativeHandle.toInt(), 0)))

        // Ids an RGBA8-clamped float target read as entity 0 and a half-float one rounded to a neighbour
        for (id in listOf(0, 7, 2049, 70_001)) {
            val encoded = EntityIdEncoder.encode(id).toInt()
            api.framebufferBytes = byteArrayOf(encoded.toByte(), (encoded shr 8).toByte(), (encoded shr 16).toByte(), -1)
            assertEquals(id, picking.readPixel(1, 2), "id $id")
            assertEquals(Gles.RGBA to Gles.UNSIGNED_BYTE, api.lastRead)
        }
        api.framebufferBytes = byteArrayOf(0, 0, 0, 0)
        assertEquals(EntityIdEncoder.decode(EntityIdEncoder.NO_ENTITY), picking.readPixel(1, 2), "a cleared texel picks nothing")
        picking.destroy()
    }

    private companion object {
        val SOURCE = """
            |#version 330 core
            |void main() {
            |}
            |""".trimMargin()
    }
}
