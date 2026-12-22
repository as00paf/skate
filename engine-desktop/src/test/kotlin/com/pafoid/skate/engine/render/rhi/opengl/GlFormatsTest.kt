package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.CompareFunc
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.Wrap
import com.pafoid.skate.engine.render.rhi.glcommon.GlEnums
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL12
import org.lwjgl.opengl.GL13
import org.lwjgl.opengl.GL21
import org.lwjgl.opengl.GL30

class GlFormatsTest {
    @Test
    fun TextureFormats_AreSizedWithMatchingUploadFormats() {
        assertEquals(Triple(GL11.GL_RGBA8, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE), GlFormats.texture(PixelFormat.RGBA8))
        assertEquals(Triple(GL11.GL_RGB8, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE), GlFormats.texture(PixelFormat.RGB8))
        assertEquals(Triple(GL30.GL_RGB32F, GL11.GL_RGB, GL11.GL_FLOAT), GlFormats.texture(PixelFormat.RGB32F))
        assertEquals(Triple(GL30.GL_DEPTH_COMPONENT32F, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT), GlFormats.texture(PixelFormat.DEPTH32F))
    }

    @Test
    fun SrgbAndCompressedFormats_WithoutBlockCompression_AreStoredUncompressed() {
        assertEquals(Triple(GL21.GL_SRGB8_ALPHA8, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE), GlFormats.texture(PixelFormat.SRGBA8))
        assertEquals(GlFormats.texture(PixelFormat.RGBA8), GlFormats.texture(PixelFormat.COMPRESSED_RGBA))
        assertEquals(GlFormats.texture(PixelFormat.SRGBA8), GlFormats.texture(PixelFormat.COMPRESSED_SRGBA))
    }

    @Test
    fun TargetsFiltersWrapsAndCompareFunctions() {
        val targets = listOf(GL11.GL_TEXTURE_2D, GL30.GL_TEXTURE_2D_ARRAY, GL13.GL_TEXTURE_CUBE_MAP, GL12.GL_TEXTURE_3D)
        assertEquals(targets, TextureType.entries.map(GlEnums::textureTarget))
        val filters = listOf(
            GL11.GL_NEAREST, GL11.GL_LINEAR, GL11.GL_NEAREST_MIPMAP_LINEAR, GL11.GL_LINEAR_MIPMAP_LINEAR,
        )
        assertEquals(filters, Filter.entries.map(GlEnums::filter))
        assertEquals(listOf(GL11.GL_REPEAT, GL12.GL_CLAMP_TO_EDGE), Wrap.entries.map(GlEnums::wrap))
        assertEquals((0..7).map { GL11.GL_NEVER + it }, CompareFunc.entries.map(GlEnums::compare))
    }
}
