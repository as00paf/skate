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

@GpuTest
class WaterReflectionGpuTest {
    private val all = { _: String -> true }

    private var ballMirrorPixel = IntArray(2)
    private var skyOnlyWaterRect = IntArray(4)

    private fun Engine.setup(skyReflection: Boolean) {
        update(0f)
        val water = objectPosition(FeatureShowcase.POOL)
        val ball = requireNotNull(find(FeatureShowcase.BALL).getComponent<Transform>()) {
            "the Showcase ball has no transform"
        }
        ball.translation.y = water.y + FLOATING_BALL_CENTRE_ABOVE_WATER
        look(Vector3f(water).add(-0.5f, 1.0f, 7.5f), Vector3f(water).add(-0.5f, 0f, 0f))
        if (!skyReflection) requireNotNull(environment()) { "the Showcase has no environment" }.reflectionIntensity = 0f
        update(0f)
        val centre = objectPosition(FeatureShowcase.BALL)
        val camera = cameraManager.camera
        fun project(p: Vector3f): IntArray {
            val clip = Vector4f(p, 1f).mul(camera.view).mul(camera.projection)
            val x = (clip.x / clip.w * 0.5f + 0.5f) * WIDTH
            val y = (clip.y / clip.w * 0.5f + 0.5f) * HEIGHT
            return intArrayOf(x.toInt(), y.toInt())
        }
        ballMirrorPixel = project(Vector3f(centre.x, water.y - MIRROR_SAMPLE_DEPTH_UNDER_WATER, centre.z))
        val near = project(Vector3f(water.x, water.y, water.z + 2.6f))
        val far = project(Vector3f(water.x, water.y, water.z - 2.6f))
        skyOnlyWaterRect = intArrayOf(WIDTH / 2 - 240, near[1] + 4, WIDTH / 2 - 60, far[1] - 4)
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
                mirrors[name] = ballMirrorPixel.copyOf()
                bands[name] = skyOnlyWaterRect.copyOf()
                harness.png("pool-$name", frames.getValue(name))
            }
        } finally {
            PostProcessConfig.shared.quality = old
        }
        val m = mirrors.getValue("high")
        val redLow = meanRedMinusBlueInBox(frames.getValue("low"), m, 8)
        val redHigh = meanRedMinusBlueInBox(frames.getValue("high"), m, 8)
        val b = bands.getValue("high")
        val lumaSky = meanLumaInRect(frames.getValue("high"), b)
        val lumaNoSky = meanLumaInRect(frames.getValue("nosky"), b)
        println(
            "REN-126 ball mirror at ${m.toList()}: red-blue low %.1f high %.1f | ".format(redLow, redHigh) +
                "water band ${b.toList()} luma sky %.1f no sky %.1f".format(lumaSky, lumaNoSky),
        )
        assertTrue(m.contentEquals(mirrors.getValue("low")), "same view in both frames")
        assertTrue(redHigh > redLow + 40, "SSR puts the red ball's mirror image under it")
        assertTrue(lumaSky > lumaNoSky + 10, "the water reflects the sky")
    }

    private fun meanRedMinusBlueInBox(rgba: ByteArray, p: IntArray, r: Int): Double {
        var sum = 0.0
        var n = 0
        for (y in p[1] - r..p[1] + r) for (x in p[0] - r..p[0] + r) {
            val i = (y.coerceIn(0, HEIGHT - 1) * WIDTH + x.coerceIn(0, WIDTH - 1)) * 4
            sum += (rgba[i].toInt() and 0xFF) - (rgba[i + 2].toInt() and 0xFF)
            n++
        }
        return sum / n
    }

    private fun meanLumaInRect(rgba: ByteArray, rect: IntArray): Double {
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
        const val FLOATING_BALL_CENTRE_ABOVE_WATER = 0.2f
        const val MIRROR_SAMPLE_DEPTH_UNDER_WATER = 0.1f
    }
}
