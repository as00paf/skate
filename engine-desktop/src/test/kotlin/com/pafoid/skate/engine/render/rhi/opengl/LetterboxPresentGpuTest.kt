package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.launcher.GameView
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.testing.GpuTest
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
import org.lwjgl.stb.STBImageWrite.stbi_write_png
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * A FIXED 16:9 game in a 21:9 window: the back buffer is cleared to the bar colour over the whole
 * window, then the frame is blitted into [GameView.letterbox]'s rect, as `GameMain.presentFrame(window, view, bars)`
 * does. The back buffer starts magenta, so only the bar clear decides the bars, and the frame (left half blue, right
 * half green) shows the blit lands in the rect, the right way round. Writes `build/ren122/present.png`.
 */
@GpuTest
class LetterboxPresentGpuTest {
    @Test
    fun FixedAspect_InAWiderWindow_ClearsTheBars_AndBlitsTheFrameIntoTheLetterboxRect() {
        assumeTrue(glfwInit(), "no GLFW")
        glfwDefaultWindowHints()
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
        val handle = glfwCreateWindow(W, H, "ren122", 0, 0)
        check(handle != 0L) { "no window" }
        glfwMakeContextCurrent(handle)
        val device = OpenGlDevice.create()
        val targets = ArrayList<RhiRenderTarget>()
        try {
            val fw = IntArray(1)
            val fh = IntArray(1)
            glfwGetFramebufferSize(handle, fw, fh)
            val window = IntRect(0, 0, fw[0], fh[0])
            val view = GameView.letterbox(window.width, window.height, 16f / 9f)
            assertTrue(view.x > 0 && view.width < window.width, "16:9 pillarboxes a 21:9 window, got $view in $window")

            // The frame renders at the view's size (GameMain): left half blue, right half green
            val commands = device.commandList()
            val frame = target(device, view.width, view.height).also(targets::add)
            val half = target(device, view.width / 2, view.height).also(targets::add)
            clear(device, frame, GREEN)
            clear(device, half, BLUE)
            commands.blit(half, frame, dstRect = IntRect(0, 0, view.width / 2, view.height), filter = Filter.NEAREST)

            // A back buffer nothing presented to yet
            commands.beginPass(null, clear = ClearValues(color = MAGENTA), viewport = window)
            commands.endPass()

            // The present: bars over the window, then the frame in the view
            commands.beginPass(null, clear = ClearValues(color = BAR), viewport = window)
            commands.endPass()
            commands.blit(frame, null, dstRect = view, filter = Filter.LINEAR)

            val pixels = readBackBuffer(device, window)
            png(pixels, window)
            val (bars, failures) = check(pixels, window, view)
            println("ren122: window $window, view $view, $bars bar pixels, ${failures.size} wrong")
            assertTrue(bars > 0, "no bar pixels in $window around $view")
            assertTrue(failures.isEmpty(), "${failures.size} of ${window.width * window.height} pixels wrong:\n" +
                failures.take(MAX_REPORTED).joinToString("\n"))
        } finally {
            targets.forEach { runCatching { it.close() } }
            runCatching { device.close() }
            RhiContext.device = null
            glfwDestroyWindow(handle)
        }
    }

    /** The bar pixel count, and one line per pixel that is not the bar colour outside [view] or the frame inside. */
    private fun check(pixels: ByteArray, window: IntRect, view: IntRect): Pair<Int, List<String>> {
        val failures = ArrayList<String>()
        var bars = 0
        for (y in 0 until window.height) for (x in 0 until window.width) {
            val inView = x >= view.x && x < view.x + view.width && y >= view.y && y < view.y + view.height
            val expected = when {
                !inView -> BAR.also { bars++ }
                x < view.x + view.width / 2 -> BLUE
                else -> GREEN
            }
            val p = x + y * window.width
            if (!matches(pixels, p, expected)) failures += "($x, $y): ${rgb(pixels, p)}, expected ${expected.toList()}"
        }
        return bars to failures
    }

    private fun target(device: OpenGlDevice, width: Int, height: Int) =
        device.createRenderTarget(RenderTargetDesc(width, height, depth = null))

    private fun clear(device: OpenGlDevice, target: RhiRenderTarget, color: FloatArray) {
        device.commandList().beginPass(target, clear = ClearValues(color = color))
        device.commandList().endPass()
    }

    private fun readBackBuffer(device: OpenGlDevice, window: IntRect): ByteArray {
        val buffer = ByteBuffer.allocateDirect(window.width * window.height * 4).order(ByteOrder.nativeOrder())
        device.readPixels(null, 0, window, PixelFormat.RGBA8, buffer)
        return ByteArray(buffer.capacity()).also { buffer.get(0, it) }
    }

    private fun matches(pixels: ByteArray, p: Int, expected: FloatArray) =
        (0..2).all { abs((pixels[p * 4 + it].toInt() and 0xFF) - (expected[it] * 255f).toInt()) <= TOLERANCE }

    private fun rgb(pixels: ByteArray, p: Int) = (0..2).map { pixels[p * 4 + it].toInt() and 0xFF }

    /** Bottom row first, as read; flipped for the PNG. */
    private fun png(pixels: ByteArray, window: IntRect) {
        val out = File("build/ren122").apply { mkdirs() }
        val row = window.width * 4
        val buffer = ByteBuffer.allocateDirect(pixels.size)
        for (y in window.height - 1 downTo 0) buffer.put(pixels, y * row, row)
        buffer.flip()
        stbi_write_png(File(out, "present.png").absolutePath, window.width, window.height, 4, buffer, row)
    }

    private companion object {
        /** 21:9. */
        const val W = 840
        const val H = 360
        const val TOLERANCE = 2
        const val MAX_REPORTED = 10
        val BAR = floatArrayOf(0.2f, 0.4f, 0.6f, 1f)
        val MAGENTA = floatArrayOf(1f, 0f, 1f, 1f)
        val BLUE = floatArrayOf(0f, 0f, 1f, 1f)
        val GREEN = floatArrayOf(0f, 1f, 0f, 1f)
    }
}
