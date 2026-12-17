package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.PixelFormat
import org.lwjgl.opengl.GL11.GL_DEPTH_COMPONENT
import org.lwjgl.opengl.GL11.GL_FLOAT
import org.lwjgl.opengl.GL11.GL_RED
import org.lwjgl.opengl.GL11.GL_RGB
import org.lwjgl.opengl.GL11.GL_RGB8
import org.lwjgl.opengl.GL11.GL_RGBA
import org.lwjgl.opengl.GL11.GL_RGBA8
import org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE
import org.lwjgl.opengl.GL13
import org.lwjgl.opengl.GL21
import org.lwjgl.opengl.GL30.GL_DEPTH_COMPONENT32F
import org.lwjgl.opengl.GL30.GL_R8
import org.lwjgl.opengl.GL30.GL_RGB32F
import org.lwjgl.opengl.GL30.GL_RGBA16F

/** The desktop texture formats; the enums both GL backends share are in `GlEnums`. */
internal object GlFormats {
    fun texture(format: PixelFormat): Triple<Int, Int, Int> = when (format) {
        PixelFormat.R8 -> Triple(GL_R8, GL_RED, GL_UNSIGNED_BYTE)
        PixelFormat.RGB8 -> Triple(GL_RGB8, GL_RGB, GL_UNSIGNED_BYTE)
        PixelFormat.RGBA8 -> Triple(GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE)
        PixelFormat.SRGBA8 -> Triple(GL21.GL_SRGB8_ALPHA8, GL_RGBA, GL_UNSIGNED_BYTE)
        PixelFormat.COMPRESSED_RGBA -> Triple(GL13.GL_COMPRESSED_RGBA, GL_RGBA, GL_UNSIGNED_BYTE)
        PixelFormat.COMPRESSED_SRGBA -> Triple(GL21.GL_COMPRESSED_SRGB_ALPHA, GL_RGBA, GL_UNSIGNED_BYTE)
        PixelFormat.RGB32F -> Triple(GL_RGB32F, GL_RGB, GL_FLOAT)
        PixelFormat.RGBA16F -> Triple(GL_RGBA16F, GL_RGBA, GL_FLOAT)
        PixelFormat.DEPTH32F -> Triple(GL_DEPTH_COMPONENT32F, GL_DEPTH_COMPONENT, GL_FLOAT)
    }
}
