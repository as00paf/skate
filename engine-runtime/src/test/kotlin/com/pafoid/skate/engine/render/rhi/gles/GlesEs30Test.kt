package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.PickingTexture
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.ShaderDesc
import com.pafoid.skate.engine.render.rhi.ShaderLimits
import com.pafoid.skate.engine.render.rhi.glcommon.Gl
import com.pafoid.skate.engine.utils.EntityIdEncoder
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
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
        assertEquals(GlslToGles.ES30_LIMITS, device.caps.shaderLimits)
        assertEquals(GlslToGles.ES30_LIMITS.getValue(ShaderLimits.MAX_LIGHTS), device.caps.shaderLimit(ShaderLimits.MAX_LIGHTS, 64))
        assertEquals(3, device.caps.shaderLimit(ShaderLimits.MAX_LIGHTS, 3), "never above what the shaders declare")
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
        assertEquals(emptyMap<String, Int>(), device.caps.shaderLimits)
        assertEquals(64, device.caps.shaderLimit(ShaderLimits.MAX_LIGHTS, 64))
        device.createShader(ShaderDesc("s", SOURCE, SOURCE))
        assertTrue(api.sources.values.all { it.startsWith(GlslToGles.VERSION) })
        assertEquals(Gl.RGBA16F, colorFormat(FakeGlesApi(), PixelFormat.RGBA16F))
        assertEquals(Gl.RGBA32F, colorFormat(FakeGlesApi(), PixelFormat.RGB32F))
    }

    @Test
    fun Rgba16fTarget_FallsBackByExtension() {
        assertEquals(Gl.RGBA16F, colorFormat(es30(GlesFeatures.COLOR_BUFFER_FLOAT), PixelFormat.RGBA16F))
        assertEquals(Gl.RGBA16F, colorFormat(es30(GlesFeatures.COLOR_BUFFER_HALF_FLOAT), PixelFormat.RGBA16F))
        assertEquals(Gl.R11F_G11F_B10F, colorFormat(es30(GlesFeatures.PACKED_FLOAT_TARGET), PixelFormat.RGBA16F))
        assertEquals(Gl.RGBA8, colorFormat(es30(), PixelFormat.RGBA16F))
    }

    @Test
    fun Rgb32fTarget_FallsBackByExtension_ToRgba8WithoutAFloatColorBuffer() {
        assertEquals(Gl.RGBA32F, colorFormat(es30(GlesFeatures.COLOR_BUFFER_FLOAT), PixelFormat.RGB32F))
        assertEquals(Gl.RGBA16F, colorFormat(es30(GlesFeatures.COLOR_BUFFER_HALF_FLOAT), PixelFormat.RGB32F))
        assertEquals(Gl.RGBA8, colorFormat(es30(), PixelFormat.RGB32F))
    }

    @Test
    fun Rgba16fTargetStoredAsRgba8_ReadsBackAsFloats() {
        val api = es30()
        val device = GlesDevice.create(api)
        val target = device.createRenderTarget(RenderTargetDesc(2, 1, colors = listOf(PixelFormat.RGBA16F), depth = null))
        api.framebufferBytes = byteArrayOf(0, 51, -1, -128, 255.toByte(), 0, 102, 0)
        val out = ByteBuffer.allocateDirect(2 * 16).order(ByteOrder.nativeOrder())
        device.readPixels(target, 0, IntRect(0, 0, 2, 1), PixelFormat.RGBA16F, out)
        assertEquals(Gl.RGBA to Gl.UNSIGNED_BYTE, api.lastRead)
        val floats = FloatArray(8) { out.getFloat(it * 4) }
        val expected = floatArrayOf(0f, 0.2f, 1f, 128 / 255f, 1f, 0f, 0.4f, 0f)
        for (i in expected.indices) assertEquals(expected[i], floats[i], 1e-6f, "channel $i")
    }

    @Test
    fun AsyncReadback_ConvertsLikeReadPixels_AndReusesItsBuffer() {
        val api = es30()
        val device = GlesDevice.create(api)
        val target = device.createRenderTarget(RenderTargetDesc(2, 1, colors = listOf(PixelFormat.RGBA16F), depth = null))
        api.framebufferBytes = byteArrayOf(0, 51, -1, -128, 255.toByte(), 0, 102, 0)
        val area = IntRect(0, 0, 2, 1)
        val direct = ByteBuffer.allocateDirect(2 * 16).order(ByteOrder.nativeOrder())
        device.readPixels(target, 0, area, PixelFormat.RGBA16F, direct)
        val before = api.live("buffer")

        api.gpuBusy = true
        val readback = device.readPixelsAsync(target, 0, area, PixelFormat.RGBA16F)
        assertEquals(false, readback.isReady, "the GPU is still busy")
        api.gpuBusy = false
        assertEquals(true, readback.isReady)
        val out = ByteBuffer.allocateDirect(readback.size).order(ByteOrder.nativeOrder())
        readback.read(out)
        assertEquals(direct, out)
        assertEquals(0, out.position())

        readback.close()
        assertThrows<IllegalStateException> { readback.read(out) }
        device.readPixelsAsync(target, 0, area, PixelFormat.RGBA16F).close()
        assertEquals(before + 1, api.live("buffer"), "one buffer, reused")
        assertEquals(emptySet<Long>(), api.fences, "every fence is deleted")
        assertEquals(emptyList<String>(), api.stale)
    }

    @Test
    fun AsyncReadback_LostWithTheContext_SaysSo() {
        val api = es30()
        val device = GlesDevice.create(api)
        val target = device.createRenderTarget(RenderTargetDesc(1, 1))
        val readback = device.readPixelsAsync(target, 0, IntRect(0, 0, 1, 1), PixelFormat.RGBA8)
        device.onContextLost()
        api.loseContext()
        device.restore()
        assertEquals(true, readback.isReady)
        assertThrows<IllegalStateException> { readback.read(ByteBuffer.allocateDirect(4)) }
        readback.close()
        device.readPixelsAsync(target, 0, IntRect(0, 0, 1, 1), PixelFormat.RGBA8).close()
        assertEquals(emptyList<String>(), api.stale)
    }

    @Test
    fun Rgba16fTarget_WithAFloatColorBuffer_ReadsFloats() {
        val api = es30(GlesFeatures.COLOR_BUFFER_FLOAT)
        val device = GlesDevice.create(api)
        val target = device.createRenderTarget(RenderTargetDesc(1, 1, colors = listOf(PixelFormat.RGBA16F), depth = null))
        device.readPixels(target, 0, IntRect(0, 0, 1, 1), PixelFormat.RGBA16F, ByteBuffer.allocateDirect(16))
        assertEquals(Gl.RGBA to Gl.FLOAT, api.lastRead)
    }

    /** Reads [pixels] of a [format] target on [api] and returns the floats; the driver answers [read] to the query. */
    private fun readFloats(api: FakeGlesApi, format: PixelFormat, read: Pair<Int, Int>, bytes: ByteBuffer, pixels: Int): FloatArray {
        val device = GlesDevice.create(api)
        val target = device.createRenderTarget(RenderTargetDesc(pixels, 1, colors = listOf(format), depth = null))
        api.implementationRead = read
        api.framebufferBytes = ByteArray(bytes.remaining()).also { bytes.get(it) }
        val channels = if (format == PixelFormat.RGB32F) 3 else 4
        val out = ByteBuffer.allocateDirect(pixels * channels * 4).order(ByteOrder.nativeOrder())
        device.readPixels(target, 0, IntRect(0, 0, pixels, 1), format, out)
        assertEquals(read, api.lastRead, "the read takes the driver's pair")
        return FloatArray(pixels * channels) { out.getFloat(it * 4) }
    }

    private fun native(size: Int, fill: (ByteBuffer) -> Unit): ByteBuffer =
        ByteBuffer.allocate(size).order(ByteOrder.nativeOrder()).also { fill(it); it.flip() }

    @Test
    fun Rgba16fTarget_WithOnlyHalfFloat_ReadsTheDriversHalfFloatPair() {
        val halves = native(16) { b -> listOf(0x3C00, 0x3800, 0xC000, 0x0000, 0x7C00, 0x0001, 0x3555, 0x3C00).forEach { b.putShort(it.toShort()) } }
        val halfFloat = GlesFeatures.COLOR_BUFFER_HALF_FLOAT
        for (type in listOf(Gl.HALF_FLOAT, Gles.HALF_FLOAT_OES)) {
            val floats = readFloats(es30(halfFloat), PixelFormat.RGBA16F, Gl.RGBA to type, halves.duplicate(), 2)
            val expected = floatArrayOf(1f, 0.5f, -2f, 0f, Float.POSITIVE_INFINITY, 1f / (1 shl 24), 0.333252f, 1f)
            for (i in expected.indices) assertEquals(expected[i], floats[i], 1e-6f, "type $type channel $i")
        }
    }

    @Test
    fun Rgb32fTarget_StoredAsRgba16f_WithOnlyHalfFloat_KeepsThreeChannels() {
        val halves = native(8) { b -> listOf(0x3C00, 0x3800, 0x4000, 0x3C00).forEach { b.putShort(it.toShort()) } }
        val halfFloat = GlesFeatures.COLOR_BUFFER_HALF_FLOAT
        val floats = readFloats(es30(halfFloat), PixelFormat.RGB32F, Gl.RGBA to Gl.HALF_FLOAT, halves, 1)
        assertEquals(listOf(1f, 0.5f, 2f), floats.toList())
    }

    @Test
    fun Rgba16fTarget_StoredAsPackedFloat_ReadsPackedTexels_WithAlphaOne() {
        val texel = 0x3C0 or (0x380 shl 11) or (0x200 shl 22)
        val floats = readFloats(
            es30(GlesFeatures.PACKED_FLOAT_TARGET), PixelFormat.RGBA16F, Gl.RGB to Gl.UNSIGNED_INT_10F_11F_11F_REV,
            native(4) { it.putInt(texel) }, 1,
        )
        assertEquals(listOf(1f, 0.5f, 2f, 1f), floats.toList())
    }

    @Test
    fun Rgba16fTarget_StoredAsPackedFloat_ReadsRgbHalvesOrFloats() {
        val halves = native(6) { b -> listOf(0x3800, 0x3C00, 0x0000).forEach { b.putShort(it.toShort()) } }
        val packed = GlesFeatures.PACKED_FLOAT_TARGET
        val fromHalves = readFloats(es30(packed), PixelFormat.RGBA16F, Gl.RGB to Gl.HALF_FLOAT, halves, 1)
        assertEquals(listOf(0.5f, 1f, 0f, 1f), fromHalves.toList())
        val floats = native(12) { b -> floatArrayOf(0.25f, 3f, 0.75f).forEach { b.putFloat(it) } }
        val fromFloats = readFloats(es30(packed), PixelFormat.RGBA16F, Gl.RGB to Gl.FLOAT, floats, 1)
        assertEquals(listOf(0.25f, 3f, 0.75f, 1f), fromFloats.toList())
    }

    @Test
    fun Rgba16fTarget_WithOnlyHalfFloat_AndAnUnknownDriverPair_ReadsHalfFloats() {
        val api = es30(GlesFeatures.COLOR_BUFFER_HALF_FLOAT)
        val device = GlesDevice.create(api)
        val target = device.createRenderTarget(RenderTargetDesc(1, 1, colors = listOf(PixelFormat.RGBA16F), depth = null))
        api.implementationRead = Gl.RGBA to Gl.UNSIGNED_BYTE
        device.readPixels(target, 0, IntRect(0, 0, 1, 1), PixelFormat.RGBA16F, ByteBuffer.allocateDirect(16))
        assertEquals(Gl.RGBA to Gl.HALF_FLOAT, api.lastRead)
    }

    @Test
    fun Rgba16fTarget_WithOnlyHalfFloat_WhenTheDriverRefusesTheQuery_ReadsHalfFloats_AndLeavesNoError() {
        val api = es30(GlesFeatures.COLOR_BUFFER_HALF_FLOAT)
        api.refuseImplementationRead = true
        val halves = native(8) { b -> listOf(0x3400, 0x3E00, 0x4200, 0x3800).forEach { b.putShort(it.toShort()) } }
        val floats = readFloats(api, PixelFormat.RGBA16F, Gl.RGBA to Gl.HALF_FLOAT, halves, 1)
        assertEquals(listOf(0.25f, 1.5f, 3f, 0.5f), floats.toList())
        assertEquals(Gl.NO_ERROR, api.getError(), "the refused query's error stays behind")
    }

    @Test
    fun ImplementationRead_IsAskedOncePerContext() {
        val api = es30(GlesFeatures.COLOR_BUFFER_HALF_FLOAT)
        api.implementationRead = Gl.RGBA to Gl.HALF_FLOAT
        val device = GlesDevice.create(api)
        val target = device.createRenderTarget(RenderTargetDesc(1, 1, colors = listOf(PixelFormat.RGBA16F), depth = null))
        repeat(3) { device.readPixels(target, 0, IntRect(0, 0, 1, 1), PixelFormat.RGBA16F, ByteBuffer.allocateDirect(16)) }
        assertEquals(2, api.implementationQueries, "format and type, once")
        device.onContextLost()
        api.loseContext()
        device.restore()
        device.readPixels(target, 0, IntRect(0, 0, 1, 1), PixelFormat.RGBA16F, ByteBuffer.allocateDirect(16))
        assertEquals(4, api.implementationQueries, "asked again on the new context")
    }

    @Test
    fun SmallFloats_DecodeSubnormalsSpecialsAndSigns() {
        assertEquals(6.1035156e-5f, GlesReadback.halfToFloat(0x0400))
        assertEquals(65504f, GlesReadback.halfToFloat(0x7BFF))
        assertEquals(Float.NEGATIVE_INFINITY, GlesReadback.halfToFloat(0xFC00))
        assertTrue(GlesReadback.halfToFloat(0x7E00).isNaN())
        assertEquals(-0f, GlesReadback.halfToFloat(0x8000))
        assertEquals(65024f, GlesReadback.packedChannel(0x7BF, 0), "largest 11-bit float")
        assertEquals(64512f, GlesReadback.packedChannel(0x3DF shl 22, 2), "largest 10-bit float")
        assertEquals(1f / (1 shl 20), GlesReadback.packedChannel(1 shl 11, 1), "smallest 11-bit subnormal")
    }

    @Test
    fun PickingTarget_WithoutAFloatColorBuffer_IsRgba8_AndReadsBackTheExactEntity() {
        val api = es30()
        val device = GlesDevice.create(api)
        assertFalse(device.features.colorBufferFloat || device.features.colorBufferHalfFloat || device.features.packedFloatTarget)
        val picking = PickingTexture(4, 4) { device }
        val pickingTexture = picking.target.colorTexture().nativeHandle.toInt()
        assertEquals(Gl.RGBA8, api.internalFormats.getValue(listOf(pickingTexture, 0)))

        for (id in listOf(0, 7, 2049, 70_001)) {
            val encoded = EntityIdEncoder.encode(id).toInt()
            api.framebufferBytes = byteArrayOf(encoded.toByte(), (encoded shr 8).toByte(), (encoded shr 16).toByte(), -1)
            assertEquals(id, picking.readPixel(1, 2), "id $id")
            assertEquals(Gl.RGBA to Gl.UNSIGNED_BYTE, api.lastRead)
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
