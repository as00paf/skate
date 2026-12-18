package com.pafoid.skate.engine.render.capture

import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.testing.GpuTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR
import org.lwjgl.glfw.GLFW.GLFW_FALSE
import org.lwjgl.glfw.GLFW.GLFW_VISIBLE
import org.lwjgl.glfw.GLFW.glfwCreateWindow
import org.lwjgl.glfw.GLFW.glfwDefaultWindowHints
import org.lwjgl.glfw.GLFW.glfwDestroyWindow
import org.lwjgl.glfw.GLFW.glfwGetFramebufferSize
import org.lwjgl.glfw.GLFW.glfwInit
import org.lwjgl.glfw.GLFW.glfwMakeContextCurrent
import org.lwjgl.glfw.GLFW.glfwWindowHint
import org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT
import org.lwjgl.opengl.GL11.GL_SCISSOR_TEST
import org.lwjgl.opengl.GL11.glClear
import org.lwjgl.opengl.GL11.glClearColor
import org.lwjgl.opengl.GL11.glDisable
import org.lwjgl.opengl.GL11.glEnable
import org.lwjgl.opengl.GL11.glScissor
import org.lwjgl.stb.STBImage.stbi_image_free
import org.lwjgl.stb.STBImage.stbi_load
import java.io.File
import java.nio.ByteBuffer

/**
 * The run lane capture reads the real default framebuffer before the swap and writes an upright, opaque PNG and a JPEG
 * frame: the back buffer is cleared blue with a red top half (alpha 0), the PNG must be red on top and blue below,
 * fully opaque. Writes to `build/ren103`.
 */
@GpuTest
class RunCaptureGpuTest {

    @Test
    fun Capture_ReadsTheBackBuffer_UprightAndOpaque_ToPngAndJpeg() {
        assumeTrue(glfwInit(), "no GLFW")
        glfwDefaultWindowHints()
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
        val window = glfwCreateWindow(64, 48, "run-capture", 0, 0)
        check(window != 0L) { "no window" }
        try {
            glfwMakeContextCurrent(window)
            val device = OpenGlDevice.create()
            val w = IntArray(1)
            val h = IntArray(1)
            glfwGetFramebufferSize(window, w, h)
            val (width, height) = w[0] to h[0]

            glClearColor(0f, 0f, 1f, 0f)
            glClear(GL_COLOR_BUFFER_BIT)
            glEnable(GL_SCISSOR_TEST)
            glScissor(0, height / 2, width, height - height / 2)  // GL's top half
            glClearColor(1f, 0f, 0f, 0f)
            glClear(GL_COLOR_BUFFER_BIT)
            glDisable(GL_SCISSOR_TEST)

            val out = File("build/ren103").apply { deleteRecursively() }
            val capture = checkNotNull(RunCapture.fromEnvironment(mapOf(
                RunCapture.ENV_DIR to out.path, RunCapture.ENV_SHOTS to "0", RunCapture.ENV_FPS to "5",
            )))
            capture.onFrame(device, 0.0, width, height, closing = false)
            capture.flush()

            val png = File(out, "shot-0s.png")
            assertTrue(png.isFile, "no $png")
            val frames = File(out, "frames").listFiles().orEmpty().map { it.name }
            assertEquals(listOf("frame-0000000.jpg"), frames)

            val pw = IntArray(1)
            val ph = IntArray(1)
            val pc = IntArray(1)
            val pixels: ByteBuffer = checkNotNull(stbi_load(png.path, pw, ph, pc, 4)) { "unreadable $png" }
            try {
                assertEquals(width, pw[0])
                assertEquals(height, ph[0])
                fun px(x: Int, y: Int) = (0 until 4).map { pixels.get((y * width + x) * 4 + it).toInt() and 0xFF }
                assertEquals(listOf(255, 0, 0, 255), px(width / 2, 2), "top of the image is GL's top half (red), opaque")
                assertEquals(listOf(0, 0, 255, 255), px(width / 2, height - 3), "bottom is blue, opaque")
            } finally {
                stbi_image_free(pixels)
            }
        } finally {
            glfwDestroyWindow(window)
        }
    }
}
