package com.pafoid.skate.engine.render.post

import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.capture.CaptureCamera
import com.pafoid.skate.engine.render.capture.CaptureView
import com.pafoid.skate.engine.render.capture.CapturedFrame
import com.pafoid.skate.engine.render.capture.LuminanceStats
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.templates.createWithShowcase
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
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
import org.lwjgl.glfw.GLFW.glfwInit
import org.lwjgl.glfw.GLFW.glfwMakeContextCurrent
import org.lwjgl.glfw.GLFW.glfwWindowHint
import org.lwjgl.stb.STBImageWrite.stbi_write_png
import java.io.File
import java.nio.ByteBuffer

/**
 * The default ACES fitted curve gives the skate MainScene (behind the skater) and the Feature Showcase (its overview)
 * a wider luminance spread (2nd to 98th percentile) than Reinhard, without clipping: the 98th percentile stays below
 * white and no more pixels reach 255 than under Reinhard (the sky dome draws display values under both curves).
 * Game UI off, so only the scene shaders' curve decides the frame. Writes `build/ren105/<scene>-<curve>.png`.
 */
@GpuTest
class ToneCurveContrastGpuTest {
    private val out = File("build/ren105").apply { mkdirs() }

    @Test
    fun AcesFitted_WidensTheSpread_WithoutClipping_OnMainSceneAndShowcase() {
        assumeTrue(glfwInit(), "no GLFW")
        glfwDefaultWindowHints()
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
        val window = glfwCreateWindow(64, 64, "ren105", 0, 0)
        check(window != 0L) { "no window" }
        glfwMakeContextCurrent(window)
        val device = OpenGlDevice.create()
        val engine = Engine()
        val dir = kotlin.io.path.createTempDirectory("skate-ren105").toFile()
        val config = PostProcessConfig.shared
        val saved = config.projectDefaults
        try {
            engine.start(window, device)
            engine.resizeFrameBuffer(W, H)
            check(ProjectManager(engine).createWithShowcase(engine, engine.serializer, "Ren105", dir).isSuccess)
            val main = engine.sceneManager.openScenes.first { it.name != BackendParityHarness.SHOWCASE }
            val showcase = engine.sceneManager.openScenes.first { it.name == BackendParityHarness.SHOWCASE }

            val failures = ArrayList<String>()
            for ((name, scene, camera) in listOf(
                Triple("main", main, behindSkater(main)),
                Triple("showcase", showcase, CaptureCamera.Free.lookingAt(Vector3f(0f, 40f, 72f), Vector3f(0f, 0f, 0f),
                    fov = 45f)),
            )) {
                if (engine.sceneManager.currentScene !== scene) engine.sceneManager.switchScene(scene)
                val reinhard = frame(engine, camera, filmic = false).also { png("$name-reinhard", it) }
                val aces = frame(engine, camera, filmic = true).also { png("$name-aces", it) }
                val r = LuminanceStats.of(reinhard)
                val a = LuminanceStats.of(aces)
                val clipR = clipped(reinhard)
                val clipA = clipped(aces)
                println(
                    "ren105 $name: reinhard $r spread ${r.spread} clipped $clipR, " +
                        "aces $a spread ${a.spread} clipped $clipA",
                )
                if (a.spread < r.spread * MIN_GAIN) {
                    failures += "$name: ACES spread ${a.spread} is not ${MIN_GAIN}x Reinhard's ${r.spread}"
                }
                if (a.high >= MAX_HIGH) failures += "$name: ACES 98th percentile ${a.high} is clipped (>= $MAX_HIGH)"
                if (clipA > clipR + W * H / 200) failures += "$name: ACES clips $clipA pixels, Reinhard $clipR"
            }
            assertTrue(failures.isEmpty(), failures.joinToString("\n"))
        } finally {
            config.projectDefaults = saved
            runCatching { engine.destroy() }
            runCatching { device.close() }
            glfwDestroyWindow(window)
            runCatching { dir.deleteRecursively() }
        }
    }

    private fun behindSkater(scene: Scene): CaptureCamera {
        val skater =
            checkNotNull(scene.findFirstByName("Skater")?.getComponent<Transform>()) { "no skater" }.translation
        return CaptureCamera.Free.lookingAt(Vector3f(skater).add(0f, 2.2f, 4f), Vector3f(skater).add(0f, 1.2f, 0f),
            fov = 45f)
    }

    private fun frame(engine: Engine, camera: CaptureCamera, filmic: Boolean): CapturedFrame {
        val config = PostProcessConfig.shared
        config.projectDefaults = config.projectDefaults.copy(sceneFilmicCurve = filmic, sceneExposure = 1f)
        engine.renderer.capture = CaptureView(camera, ui = false)
        try {
            repeat(FRAMES) { engine.update(1f / 60f) }
        } finally {
            engine.renderer.capture = null
        }
        return engine.renderer.readFrame()
    }

    /** Pixels with any channel at 255. */
    private fun clipped(f: CapturedFrame): Int =
        (0 until f.width * f.height).count { p -> (0..2).any { f.rgba[p * 4 + it].toInt() and 0xFF == 255 } }

    private fun png(name: String, f: CapturedFrame) {
        val buffer = ByteBuffer.allocateDirect(f.rgba.size).put(f.rgba).flip() as ByteBuffer
        stbi_write_png(File(out, "$name.png").absolutePath, f.width, f.height, 4, buffer, f.width * 4)
    }

    private companion object {
        const val W = 640
        const val H = 400
        const val FRAMES = 5
        const val MIN_GAIN = 1.15f
        const val MAX_HIGH = 250
    }
}
