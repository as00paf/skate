package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.testing.GpuTest
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR
import org.lwjgl.glfw.GLFW.GLFW_FALSE
import org.lwjgl.glfw.GLFW.GLFW_VISIBLE
import org.lwjgl.glfw.GLFW.glfwCreateWindow
import org.lwjgl.glfw.GLFW.glfwDefaultWindowHints
import org.lwjgl.glfw.GLFW.glfwDestroyWindow
import org.lwjgl.glfw.GLFW.glfwInit
import org.lwjgl.glfw.GLFW.glfwMakeContextCurrent
import org.lwjgl.glfw.GLFW.glfwWindowHint
import org.lwjgl.opengl.GL11.GL_NO_ERROR
import org.lwjgl.opengl.GL11.GL_PACK_ALIGNMENT
import org.lwjgl.opengl.GL11.GL_RED
import org.lwjgl.opengl.GL11.GL_RGBA
import org.lwjgl.opengl.GL11.GL_TEXTURE_2D
import org.lwjgl.opengl.GL11.GL_TEXTURE_WIDTH
import org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE
import org.lwjgl.opengl.GL11.glBindTexture
import org.lwjgl.opengl.GL11.glGetError
import org.lwjgl.opengl.GL11.glGetTexImage
import org.lwjgl.opengl.GL11.glGetTexLevelParameteri
import org.lwjgl.opengl.GL11.glPixelStorei
import java.nio.ByteBuffer

/** A region uploaded into a texture no [RhiTexture.upload] allocated is stored, not dropped by GL. */
@GpuTest
class GlTextureRegionUploadGpuTest {
    @Test
    fun UploadRegion_IntoAFreshTexture_AllocatesLevel0_AndReadsBack() {
        assumeTrue(glfwInit(), "no GLFW")
        withGl { device ->
            // Odd width: R8 rows are not 4-byte aligned
            val r8 = device.createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.R8, 5, 3))
            r8.uploadRegion(1, 1, 3, 2, direct(byteArrayOf(10, 20, 30, 40, 50, 60)))
            assertEquals(GL_NO_ERROR, glGetError(), "the region upload raised a GL error")
            assertEquals(5, levelWidth(device, r8), "level 0 has storage")
            val red = readBack(device, r8, GL_RED, 1)
            assertArrayEquals(byteArrayOf(10, 20, 30), red.copyOfRange(6, 9))
            assertArrayEquals(byteArrayOf(40, 50, 60), red.copyOfRange(11, 14))

            val rgba = device.createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, 2, 2))
            val pixels = ByteArray(16) { (it * 7).toByte() }
            rgba.uploadRegion(0, 0, 2, 2, direct(pixels))
            assertEquals(GL_NO_ERROR, glGetError(), "the region upload raised a GL error")
            assertArrayEquals(pixels, readBack(device, rgba, GL_RGBA, 4))

            // A later region keeps what the first one wrote
            rgba.uploadRegion(1, 1, 1, 1, direct(byteArrayOf(1, 2, 3, 4)))
            val patched = pixels.copyOf().also { byteArrayOf(1, 2, 3, 4).copyInto(it, 12) }
            assertArrayEquals(patched, readBack(device, rgba, GL_RGBA, 4))
            r8.close(); rgba.close()
        }
    }

    private fun direct(bytes: ByteArray): ByteBuffer = ByteBuffer.allocateDirect(bytes.size).put(bytes).flip()

    private fun levelWidth(device: OpenGlDevice, texture: RhiTexture): Int {
        glBindTexture(GL_TEXTURE_2D, texture.nativeHandle.toInt())
        return glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH).also { device.bindings.invalidate() }
    }

    private fun readBack(device: OpenGlDevice, texture: RhiTexture, format: Int, bytesPerPixel: Int): ByteArray {
        val out = ByteBuffer.allocateDirect(texture.desc.width * texture.desc.height * bytesPerPixel)
        glBindTexture(GL_TEXTURE_2D, texture.nativeHandle.toInt())
        glPixelStorei(GL_PACK_ALIGNMENT, 1)
        glGetTexImage(GL_TEXTURE_2D, 0, format, GL_UNSIGNED_BYTE, out)
        glPixelStorei(GL_PACK_ALIGNMENT, 4)
        device.bindings.invalidate()
        assertEquals(GL_NO_ERROR, glGetError(), "readback raised a GL error")
        return ByteArray(out.remaining()).also { out.get(it) }
    }

    private fun withGl(block: (OpenGlDevice) -> Unit) {
        glfwDefaultWindowHints()
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
        val window = glfwCreateWindow(16, 16, "ren93", 0, 0)
        check(window != 0L) { "no window" }
        glfwMakeContextCurrent(window)
        val device = OpenGlDevice.create()
        try {
            block(device)
        } finally {
            runCatching { device.close() }
            RhiContext.device = null
            glfwDestroyWindow(window)
        }
    }
}
