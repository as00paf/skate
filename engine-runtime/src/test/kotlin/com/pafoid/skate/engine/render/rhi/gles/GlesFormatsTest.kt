package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.glcommon.Gl
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.nio.ByteBuffer
import java.nio.ByteOrder

class GlesFormatsTest {
    @Test
    fun Texture_CompressedFormatsAreStoredUncompressed_AndFloatTargetsRenderAsRgba32f() {
        val bytes = Gl.UNSIGNED_BYTE
        assertEquals(GlesTexFormat(Gl.RGBA8, Gl.RGBA, bytes), GlesFormats.texture(PixelFormat.COMPRESSED_RGBA))
        assertEquals(GlesTexFormat(Gl.SRGB8_ALPHA8, Gl.RGBA, bytes), GlesFormats.texture(PixelFormat.COMPRESSED_SRGBA))
        assertEquals(GlesTexFormat(Gl.RGB32F, Gl.RGB, Gl.FLOAT), GlesFormats.texture(PixelFormat.RGB32F))
        assertEquals(
            GlesTexFormat(Gl.RGBA32F, Gl.RGBA, Gl.FLOAT),
            GlesFormats.texture(PixelFormat.RGB32F, attachment = true),
        )
        assertEquals(
            GlesTexFormat(Gl.DEPTH_COMPONENT32F, Gl.DEPTH_COMPONENT, Gl.FLOAT),
            GlesFormats.texture(PixelFormat.DEPTH32F),
        )
        for (format in PixelFormat.entries) GlesFormats.texture(format)
    }

    @Test
    fun FallbackLoss_NamesEveryLossyFloatTarget_AndNothingElse() {
        assertNull(GlesFormats.fallbackLoss(PixelFormat.RGB32F, Gl.RGBA32F))
        assertNull(GlesFormats.fallbackLoss(PixelFormat.RGBA16F, Gl.RGBA16F))
        assertNull(GlesFormats.fallbackLoss(PixelFormat.RGBA8, Gl.RGBA8))
        assertTrue(GlesFormats.fallbackLoss(PixelFormat.RGB32F, Gl.RGBA16F).orFail().contains("2048"))
        assertTrue(GlesFormats.fallbackLoss(PixelFormat.RGB32F, Gl.RGBA8).orFail().contains("RGBA8"))
        assertTrue(GlesFormats.fallbackLoss(PixelFormat.RGBA16F, Gl.RGBA8).orFail().contains("RGBA8"))
        assertTrue(GlesFormats.fallbackLoss(PixelFormat.RGBA16F, Gl.R11F_G11F_B10F).orFail().contains("alpha"))
    }

    @Test
    fun Filter_DepthWithoutCompareAndUnfilterableFloats_SampleNearest() {
        fun filter(filter: Filter, format: PixelFormat, compare: Boolean = false, floatLinear: Boolean = false) =
            GlesFormats.filter(filter, format, compare, floatLinear)
        assertEquals(Gl.NEAREST, filter(Filter.LINEAR, PixelFormat.DEPTH32F, floatLinear = true))
        assertEquals(Gl.LINEAR, filter(Filter.LINEAR, PixelFormat.DEPTH32F, compare = true))
        assertEquals(Gl.NEAREST_MIPMAP_NEAREST, filter(Filter.LINEAR_MIPMAP_LINEAR, PixelFormat.RGB32F))
        assertEquals(Gl.LINEAR, filter(Filter.LINEAR, PixelFormat.RGB32F, floatLinear = true))
        assertEquals(Gl.LINEAR_MIPMAP_LINEAR, filter(Filter.LINEAR_MIPMAP_LINEAR, PixelFormat.RGBA16F))
        assertEquals(Gl.NEAREST_MIPMAP_LINEAR, filter(Filter.NEAREST_MIPMAP_LINEAR, PixelFormat.RGBA8))
    }

    @Test
    fun Readback_RgbaReadsDirectly_OtherFormatsArePackedFromRgba() {
        assertTrue(GlesReadback.of(PixelFormat.RGBA8).direct)
        assertFalse(GlesReadback.of(PixelFormat.R8).direct)
        assertEquals(Gl.FLOAT, GlesReadback.of(PixelFormat.RGB32F).type)
        assertThrows<IllegalArgumentException> { GlesReadback.of(PixelFormat.DEPTH32F) }

        val rgba = ByteBuffer.wrap(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8))
        val r8 = ByteBuffer.allocate(2)
        GlesReadback.pack(PixelFormat.R8, rgba, 2, r8)
        assertArrayEquals(byteArrayOf(1, 5), r8.array())
        val rgb8 = ByteBuffer.allocate(7).position(1)
        GlesReadback.pack(PixelFormat.RGB8, rgba, 2, rgb8)
        assertArrayEquals(byteArrayOf(0, 1, 2, 3, 5, 6, 7), rgb8.array())

        val floats = ByteBuffer.allocate(32).order(ByteOrder.nativeOrder())
        floatArrayOf(1f, 2f, 3f, 4f, 5f, 6f, 7f, 8f).forEach { floats.putFloat(it) }
        val rgb32 = ByteBuffer.allocate(24).order(ByteOrder.nativeOrder())
        GlesReadback.pack(PixelFormat.RGB32F, floats, 2, rgb32)
        assertEquals(listOf(1f, 2f, 3f, 5f, 6f, 7f), (0 until 6).map { rgb32.getFloat(it * 4) })
    }

    @Test
    fun Features_ComeFromTheExtensionList_AndTheVersionStringParses() {
        val f = GlesFeatures.of(setOf(GlesFeatures.DEPTH_CLAMP, GlesFeatures.FLOAT_LINEAR))
        assertTrue(f.depthClamp && f.floatLinear && !f.timerQueries && !f.anisotropy)
        assertEquals(GlesFeatures.NONE, GlesFeatures.of(emptySet()))
        assertEquals(3 to 2, parseGlesVersion("OpenGL ES 3.2 NVIDIA 555.85"))
        assertEquals(3 to 0, parseGlesVersion("OpenGL ES 3.0 (4.5.0 - Build 32.0.101.8976)"))
        assertNull(parseGlesVersion("4.6.0 NVIDIA 555.85"))
    }
}
