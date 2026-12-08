package com.pafoid.skate.engine.render.terrain

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.SHOWCASE
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.focus
import com.pafoid.skate.game.samples.FeatureShowcase
import com.pafoid.skate.testing.GpuTest
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File

/**
 * REN-65: global snow cover whitens the Feature Showcase's Hills: the grass on their top turns bright and colourless
 * with the cover at 1. Images in `build/ren65/`.
 */
@GpuTest
class SnowCoverGpuTest {
    private val all = { _: String -> true }

    private fun Engine.environment(): EnvironmentComponent {
        val scene = checkNotNull(sceneManager.currentScene) { "no scene" }
        return scene.getComponent<EnvironmentComponent>() ?: EnvironmentComponent().also { scene.addComponent(it) }
    }

    private val views = listOf(
        ParityView("snow-off", SHOWCASE, all) { e ->
            e.environment().snowCover = 0f
            e.focus(FeatureShowcase.focusTarget(FeatureShowcase.AREAS.first { it.key == "terrain" }))
        },
        ParityView("snow-on", SHOWCASE, all) { e -> e.environment().snowCover = 1f },
    )

    @Test
    fun SnowCover_WhitensTheTerrain() {
        assumeTrue(glfwInit(), "no GLFW")
        val frames = BackendParityHarness(File("build/ren65"), WIDTH, HEIGHT).renderAll({ OpenGlDevice.create() }, gl = true, views)
        val out = File("build/ren65").apply { mkdirs() }
        for ((name, f) in frames) write(f, File(out, "$name.png"))

        /** Mean (r, g, b) over a box around upright pixel ([cx], [cy]); frames are in GL row order (bottom first). */
        fun mean(view: String, cx: Int, cy: Int, half: Int): IntArray {
            val f = frames.getValue(view)
            val sum = IntArray(3)
            for (y in cy - half..cy + half) for (x in cx - half..cx + half) {
                val o = ((HEIGHT - 1 - y) * WIDTH + x) * 4
                for (c in 0 until 3) sum[c] += f[o + c].toInt() and 255
            }
            return IntArray(3) { sum[it] / ((2 * half + 1) * (2 * half + 1)) }
        }
        // The top of the Hills, grass without snow, at about (640, 360) of the upright Terrain view
        val off = mean("snow-off", HILL_X, HILL_Y, 40)
        val on = mean("snow-on", HILL_X, HILL_Y, 40)
        println("REN-65 Hills top rgb (off, on): ${off.toList()} ${on.toList()}")
        fun luma(c: IntArray) = 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]
        fun chroma(c: IntArray) = c.max() - c.min()
        assertTrue(luma(on) > luma(off) + 25, "the Hills turn bright: ${off.toList()} -> ${on.toList()}")
        assertTrue(chroma(on) < 25 && on[2] >= on[0], "white (cool), not green: ${on.toList()}")
    }

    private fun write(f: ByteArray, file: File) {
        val image = java.awt.image.BufferedImage(WIDTH, HEIGHT, java.awt.image.BufferedImage.TYPE_INT_RGB)
        for (y in 0 until HEIGHT) for (x in 0 until WIDTH) {
            val o = ((HEIGHT - 1 - y) * WIDTH + x) * 4
            image.setRGB(x, y, ((f[o].toInt() and 255) shl 16) or ((f[o + 1].toInt() and 255) shl 8) or (f[o + 2].toInt() and 255))
        }
        javax.imageio.ImageIO.write(image, "png", file)
    }

    private companion object {
        const val WIDTH = 1280
        const val HEIGHT = 720
        const val HILL_X = 640
        const val HILL_Y = 360
    }
}
