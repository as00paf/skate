package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringSource
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.gles.GlesDevice
import com.pafoid.skate.engine.render.rhi.gles.GlesTestContext
import com.pafoid.skate.engine.render.rhi.gles.LwjglGlesApi
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.MAIN
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.SHOWCASE
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.VulkanDevice
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File

@GpuTest
class OutlinedTextParityGpuTest {
    private val out = File("build/gui71")

    private val views = listOf(
        ParityView(EDGES, MAIN, { it == "UiPass" }) { it.edges() },
        ParityView(PANEL, SHOWCASE, { true }) {},
    )

    @Test
    fun OutlinedText_ReadsOnWhiteAndOnBlack_OpenGlAndGles() {
        assumeTrue(GlesTestContext.available, "no OpenGL ES 3.2 context")
        val gl = openGl()
        val es = try {
            BackendParityHarness(out).renderAll(
                { GlesTestContext.loadFunctions(); GlesDevice.create(LwjglGlesApi) },
                gl = false, views, contextHints = GlesTestContext::hints,
            )
        } finally {
            GlesTestContext.unloadFunctions()
            RhiContext.device = null
        }
        check("gl", gl)
        check("gles", es)
        same("OpenGL ES", gl, es)
    }

    @Test
    fun OutlinedText_ReadsOnWhiteAndOnBlack_Vulkan() {
        val before = BackendParityHarness.assumeVulkan()
        val gl = openGl()
        val vk = BackendParityHarness(out).renderAll({ VulkanDevice.create() }, gl = false, views)
        check("vulkan", vk)
        same("Vulkan", gl, vk)
        BackendParityHarness.assertNoValidationErrorsSince(before)
    }

    private fun openGl(): Map<String, ByteArray> {
        assumeTrue(glfwInit(), "no GLFW")
        return BackendParityHarness(out).renderAll({ OpenGlDevice.create() }, gl = true, views)
    }

    private fun Engine.edges() {
        gameStrings.addStrings("assets/Data/strings/game")
        gameStrings.addStrings(StringSource.memory("gui71", mapOf("gui71.properties" to TEXT.toByteArray())))
        val scene = checkNotNull(sceneManager.currentScene)
        scene.children.filter { it.getComponent<CameraComponent>() == null }.forEach(scene::removeChild)
        scene.addChild(canvas())
    }

    private fun canvas(): GameObject {
        val canvas = GameObject("Edges").addComponent(UICanvasComponent(referenceWidth = 1280f, referenceHeight = 720f))
        for ((column, shade) in listOf(1f, 0f).withIndex()) {
            val tint = Vector4f(shade, shade, shade, 1f)
            canvas.addChild(at(column * HALF, 0f, 720f).addComponent(UIImageComponent(tint = tint)))
            for ((row, text) in rows(Vector4f(shade, shade, shade, 1f)).withIndex()) {
                canvas.addChild(at(column * HALF, row * ROW, ROW).addComponent(text))
            }
        }
        return canvas
    }

    private fun at(x: Float, y: Float, h: Float) =
        GameObject("Item").addComponent(UIElementComponent().placed(0f, 0f, x, y, HALF, h))

    private fun rows(background: Vector4f) = listOf(
        text(background, 72f),
        text(background, 72f).apply { outlineWidth = 4f; outlineColor.set(1f, 0f, 0f, 1f) },
        text(background, 72f).apply { shadowX = 5f; shadowY = 5f; shadowColor.set(0f, 1f, 0f, 1f) },
        text(Vector4f(1f), 72f).apply {
            outlineWidth = 100f
            outlineColor.set(0f, 0f, 1f, 1f)
            shadowX = 6f
            shadowY = 6f
        },
        text(Vector4f(1f), 28f).apply { outlineWidth = 2f; outlineColor.set(0f, 0f, 1f, 1f) },
        text(Vector4f(1f, 0.8f, 0.2f, 1f), 14f).apply { outlineWidth = 1f; outlineColor.set(0f, 0f, 0.6f, 1f) },
    )

    private fun text(color: Vector4f, size: Float) =
        UITextComponent("gui71.text", color = Vector4f(color), fontSize = size, alignX = 0.5f)

    private fun check(backend: String, frames: Map<String, ByteArray>) {
        frames.forEach { (name, rgba) -> BackendParityHarness(out).png("$name-$backend", rgba) }
        val frame = frames.getValue(EDGES)
        for ((column, half) in listOf("white", "black").withIndex()) {
            val xs = column * HALF.toInt() + 1 until (column + 1) * HALF.toInt() - 1
            fun ink(row: Int, matches: (r: Int, g: Int, b: Int) -> Boolean) =
                count(frame, xs, HEIGHT - (row + 1) * ROW.toInt() until HEIGHT - row * ROW.toInt(), matches)
            assertEquals(0, ink(0) { r, g, b -> maxOf(r, g, b) - minOf(r, g, b) > 8 }, "$backend: plain text on $half")
            val outline = ink(1) { r, g, b -> r > 200 && g < 60 && b < 60 }
            assertTrue(outline > MIN_INK, "$backend: $outline outline pixels on $half")
            val shadow = ink(2) { r, g, b -> g > 200 && r < 60 && b < 60 }
            assertTrue(shadow > MIN_INK, "$backend: $shadow shadow pixels on $half")
            val fill = ink(3) { r, g, b -> r > 200 && g > 200 && b > 200 }
            assertTrue(fill > MIN_INK, "$backend: $fill letter pixels on $half")
        }
        for ((half, xs) in mapOf("white" to SHOWCASE_WHITE, "black" to SHOWCASE_BLACK)) {
            val outline = count(frames.getValue(PANEL), xs, SHOWCASE_ROWS) { r, g, b -> b > 150 && r < 60 && g < 90 }
            assertTrue(outline > SHOWCASE_MIN_INK, "$backend: $outline outline pixels of the Showcase text on $half")
        }
    }

    private fun count(frame: ByteArray, xs: IntRange, ys: IntRange, matches: (r: Int, g: Int, b: Int) -> Boolean): Int =
        ys.sumOf { y ->
            xs.count { x ->
                val i = (y * WIDTH + x) * 4
                matches(frame[i].toInt() and 255, frame[i + 1].toInt() and 255, frame[i + 2].toInt() and 255)
            }
        }

    private fun same(candidate: String, expected: Map<String, ByteArray>, actual: Map<String, ByteArray>) {
        val harness = BackendParityHarness(File(out, candidate), candidate = candidate)
        val edges = views.filter { it.name == EDGES }
        val tolerance = BackendParityHarness.TOLERANCE
        val (report, failures) = harness.compare("UI text edges", edges, expected, actual) { tolerance }
        assertTrue(failures.isEmpty(), report)
    }

    private companion object {
        const val TEXT = "gui71.text=Runway fjord 3"
        const val EDGES = "edges"
        const val PANEL = "showcase"
        const val WIDTH = 1280
        const val HEIGHT = 720
        const val HALF = 640f
        const val ROW = 120f
        const val MIN_INK = 500
        const val SHOWCASE_MIN_INK = 200

        val SHOWCASE_WHITE = 974..1105
        val SHOWCASE_BLACK = 1107..1239
        val SHOWCASE_ROWS = 132..161
    }
}
