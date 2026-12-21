package com.pafoid.skate.engine.render.water

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.SHOWCASE
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.environment
import com.pafoid.skate.engine.render.rhi.vulkan.find
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.engine.render.rhi.vulkan.objectPosition
import com.pafoid.skate.templates.showcase.FeatureShowcase
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File

/**
 * The Showcase pool, seen from its side at eye height with the red ball floating on it. SSR (quality HIGH)
 * puts the ball's mirror image under it, which IBL alone (quality LOW) cannot; IBL reflects the sky across the water.
 * Writes `build/ren126/pool-{low,high,nosky}.png`.
 */
@GpuTest
class WaterReflectionGpuTest {
    private val all = { _: String -> true }

    /** Screen pixels (GL rows, bottom first) of the ball's mirror image and of the water band, set by [setup]. */
    private var mirror = IntArray(2)
    private var band = IntArray(4)

    private fun Engine.setup(skyReflection: Boolean) {
        update(0f) // world matrices
        val water = objectPosition(FeatureShowcase.POOL)
        // Physics does not run here: put the ball on the water, where it floats in play (no parent: world position)
        val ball = find(FeatureShowcase.BALL).getComponent<Transform>()!!
        ball.translation.y = water.y + BALL_HEIGHT
        look(Vector3f(water).add(-0.5f, 1.0f, 7.5f), Vector3f(water).add(-0.5f, 0f, 0f))
        if (!skyReflection) environment()!!.reflectionIntensity = 0f
        update(0f) // the ball's world matrix and the camera matrices for the projections below
        val centre = objectPosition(FeatureShowcase.BALL)
        val camera = cameraManager.camera
        fun project(p: Vector3f): IntArray {
            val clip = Vector4f(p, 1f).mul(camera.view).mul(camera.projection)
            val x = (clip.x / clip.w * 0.5f + 0.5f) * WIDTH
            val y = (clip.y / clip.w * 0.5f + 0.5f) * HEIGHT
            return intArrayOf(x.toInt(), y.toInt())
        }
        // The image of the ball's lower half, just under the waterline in front of it
        mirror = project(Vector3f(centre.x, water.y - MIRRORED_DROP, centre.z))
        val near = project(Vector3f(water.x, water.y, water.z + 2.6f))
        val far = project(Vector3f(water.x, water.y, water.z - 2.6f))
        // Left of the ball, where reflected rays leave the screen: only the sky (IBL) is reflected there
        band = intArrayOf(WIDTH / 2 - 240, near[1] + 4, WIDTH / 2 - 60, far[1] - 4)
    }

    @Test
    fun Pool_ReflectsTheBallWithSsr_AndTheSkyWithIbl() {
        assumeTrue(glfwInit(), "no GLFW")
        val harness = BackendParityHarness(File("build/ren126"))
        val old = PostProcessConfig.shared.quality
        val frames = LinkedHashMap<String, ByteArray>()
        val mirrors = HashMap<String, IntArray>()
        val bands = HashMap<String, IntArray>()
        try {
            for ((name, quality, sky) in listOf(
                Triple("low", PostProcessQuality.LOW, true),
                Triple("high", PostProcessQuality.HIGH, true),
                Triple("nosky", PostProcessQuality.HIGH, false),
            )) {
                PostProcessConfig.shared.quality = quality
                val view = ParityView("pool", SHOWCASE, all) { it.setup(sky) }
                frames[name] = harness.renderAll({ OpenGlDevice.create() }, gl = true, listOf(view)).getValue("pool")
                mirrors[name] = mirror.copyOf()
                bands[name] = band.copyOf()
                harness.png("pool-$name", frames.getValue(name))
            }
        } finally {
            PostProcessConfig.shared.quality = old
        }
        val m = mirrors.getValue("high")
        val redLow = redness(frames.getValue("low"), m, 8)
        val redHigh = redness(frames.getValue("high"), m, 8)
        val b = bands.getValue("high")
        val lumaSky = luma(frames.getValue("high"), b)
        val lumaNoSky = luma(frames.getValue("nosky"), b)
        println(
            "REN-126 ball mirror at ${m.toList()}: red-blue low %.1f high %.1f | ".format(redLow, redHigh) +
                "water band ${b.toList()} luma sky %.1f no sky %.1f".format(lumaSky, lumaNoSky),
        )
        assertTrue(m.contentEquals(mirrors.getValue("low")), "same view in both frames")
        assertTrue(redHigh > redLow + 40, "SSR puts the red ball's mirror image under it")
        assertTrue(lumaSky > lumaNoSky + 10, "the water reflects the sky")
    }

    /** Mean red minus blue in a (2r+1)² box. */
    private fun redness(rgba: ByteArray, p: IntArray, r: Int): Double {
        var sum = 0.0
        var n = 0
        for (y in p[1] - r..p[1] + r) for (x in p[0] - r..p[0] + r) {
            val i = (y.coerceIn(0, HEIGHT - 1) * WIDTH + x.coerceIn(0, WIDTH - 1)) * 4
            sum += (rgba[i].toInt() and 0xFF) - (rgba[i + 2].toInt() and 0xFF)
            n++
        }
        return sum / n
    }

    /** Mean luma in the rectangle x0, y0, x1, y1. */
    private fun luma(rgba: ByteArray, rect: IntArray): Double {
        var sum = 0.0
        var n = 0
        for (y in minOf(rect[1], rect[3])..maxOf(rect[1], rect[3])) for (x in rect[0]..rect[2]) {
            val i = (y.coerceIn(0, HEIGHT - 1) * WIDTH + x.coerceIn(0, WIDTH - 1)) * 4
            val r = rgba[i].toInt() and 0xFF
            val g = rgba[i + 1].toInt() and 0xFF
            sum += 0.299 * r + 0.587 * g + 0.114 * (rgba[i + 2].toInt() and 0xFF)
            n++
        }
        return sum / n
    }

    private companion object {
        const val WIDTH = 1280
        const val HEIGHT = 720

        /** Ball centre above the still surface: a 0.28 m ball floating a little sunk. */
        const val BALL_HEIGHT = 0.2f

        /** Depth under the still surface of the sampled mirror point: the mirror of a point 0.1 m under the centre. */
        const val MIRRORED_DROP = 0.1f
    }
}
