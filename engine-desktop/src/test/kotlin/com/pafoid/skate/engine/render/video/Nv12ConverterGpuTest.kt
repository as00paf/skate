package com.pafoid.skate.engine.render.video

import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.ShaderLoader
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.RhiBackend
import com.pafoid.skate.engine.render.rhi.vulkan.VulkanDevice
import com.pafoid.skate.testing.GpuTest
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
import org.lwjgl.opengl.GL11.glGetError
import java.nio.ByteBuffer

@GpuTest
class Nv12ConverterGpuTest {
    private class Patch(val name: String, val rgb: Int, val y: Int, val cb: Int, val cr: Int)

    private val top = listOf(
        Patch("white", 0xFFFFFF, 235, 128, 128),
        Patch("red", 0xFF0000, 63, 102, 240),
        Patch("green", 0x00FF00, 173, 42, 26),
        Patch("blue", 0x0000FF, 32, 240, 118),
    )
    private val bottom = listOf(
        Patch("black", 0x000000, 16, 128, 128),
        Patch("yellow", 0xFFFF00, 219, 16, 138),
        Patch("cyan", 0x00FFFF, 188, 154, 16),
        Patch("grey", 0x808080, 126, 128, 128),
    )

    private fun patchAt(x: Int, row: Int) = (if (row < HEIGHT / 2) top else bottom)[minOf(x / PATCH, 3)]

    @Test
    fun ColourPatches_BecomeLimitedRangeBt709_TopRowFirst() = onDevice { device ->
        val picture = convert(device)
        assertEquals(WIDTH * HEIGHT * 3 / 2, picture.size)
        for (row in 0 until HEIGHT) for (x in 0 until WIDTH) {
            val patch = patchAt(x, row)
            assertCode(patch.y, picture[row * WIDTH + x], "${patch.name} luma at $x, $row")
        }
        for (row in 0 until HEIGHT / 2) for (x in 0 until WIDTH / 2) {
            val patch = patchAt(x * 2, row * 2)
            val left = patchAt(maxOf(x * 2 - 1, 0), row * 2)
            val at = WIDTH * (HEIGHT + row) + x * 2
            assertCode((left.cb + 3 * patch.cb) / 4f, picture[at], "${patch.name} Cb at $x, $row")
            assertCode((left.cr + 3 * patch.cr) / 4f, picture[at + 1], "${patch.name} Cr at $x, $row")
        }
    }

    private fun assertCode(expected: Number, actual: Byte, what: String) =
        assertEquals(expected.toFloat(), (actual.toInt() and 255).toFloat(), 1.01f, what)

    private fun convert(device: RhiDevice): ByteArray {
        val pixels = ByteBuffer.allocateDirect(WIDTH * HEIGHT * 4)
        for (row in HEIGHT - 1 downTo 0) for (x in 0 until WIDTH) {
            val rgb = patchAt(x, row).rgb
            pixels.put((rgb shr 16).toByte()).put((rgb shr 8).toByte()).put(rgb.toByte()).put(0)
        }
        val frame = device.createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, WIDTH, HEIGHT))
        frame.upload(0, 0, pixels.flip())
        val shader = ShaderLoader(device = { device }).loadShader(EngineDefaults.Shaders.VIDEO_NV12)
        return Nv12Converter(device) { shader }.use { converter ->
            device.beginFrame()
            val readback = converter.read(frame)
            device.endFrame()
            val out = ByteBuffer.allocateDirect(readback.size)
            readback.use { it.read(out) }
            frame.close()
            shader.destroy()
            ByteArray(out.capacity()) { out.get(it) }
        }
    }

    private fun onDevice(test: (RhiDevice) -> Unit) {
        if (RhiBackend.selected() == RhiBackend.VULKAN) {
            val errors = VulkanDevice.validationErrors
            VulkanDevice.create(0L, validation = true).use(test)
            assertEquals(errors, VulkanDevice.validationErrors, "Vulkan validation errors")
            return
        }
        assumeTrue(glfwInit(), "no GLFW")
        glfwDefaultWindowHints()
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
        val window = glfwCreateWindow(16, 16, "nv12", 0, 0)
        check(window != 0L) { "no window" }
        glfwMakeContextCurrent(window)
        val device = OpenGlDevice.create()
        try {
            test(device)
            assertEquals(GL_NO_ERROR, glGetError())
        } finally {
            runCatching { device.close() }
            RhiContext.device = null
            glfwDestroyWindow(window)
        }
    }

    private companion object {
        const val WIDTH = 42
        const val HEIGHT = 12
        const val PATCH = 10
    }
}
