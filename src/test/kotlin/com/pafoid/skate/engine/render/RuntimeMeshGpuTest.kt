package com.pafoid.skate.engine.render

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.MAIN
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File

/**
 * REN-72 (PHY-29 29n): a cube built in memory, uploaded through [RuntimeMeshPool.shared] and drawn by a
 * RenderComponent in the main scene, then a second, smaller piece reusing the released buffers. Writes
 * `build/ren72/<view>.png`.
 */
@GpuTest
class RuntimeMeshGpuTest {
    private val geometry = { pass: String -> pass == "GeometryPass" }
    private val added = ArrayList<GameObject>()
    private var reused = false

    /** A 1 m cube scaled by [s]: 24 vertices (flat faces), 12 triangles. */
    private fun cube(s: Float): Triple<FloatArray, FloatArray, IntArray> {
        val faces = listOf(
            Vector3f(1f, 0f, 0f), Vector3f(-1f, 0f, 0f), Vector3f(0f, 1f, 0f),
            Vector3f(0f, -1f, 0f), Vector3f(0f, 0f, 1f), Vector3f(0f, 0f, -1f),
        )
        val p = ArrayList<Float>(); val n = ArrayList<Float>(); val idx = ArrayList<Int>()
        for (f in faces) {
            val u = if (f.y != 0f) Vector3f(1f, 0f, 0f) else Vector3f(0f, 1f, 0f)
            val v = Vector3f(f).cross(u)
            val base = p.size / 3
            for ((a, b) in listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f)) {
                val c = Vector3f(f).add(Vector3f(u).mul(a)).add(Vector3f(v).mul(b)).mul(0.5f * s)
                p += listOf(c.x, c.y, c.z); n += listOf(f.x, f.y, f.z)
            }
            // Counter-clockwise seen from outside: u × v = face normal
            idx += listOf(base, base + 1, base + 2, base, base + 2, base + 3)
        }
        return Triple(p.toFloatArray(), n.toFloatArray(), idx.toIntArray())
    }

    private fun clean() {
        for (go in added) {
            go.parent?.removeChild(go)
            go.components.filterIsInstance<RenderComponent>().forEach { rc -> rc.model?.let(RuntimeMeshPool.shared::release) }
        }
        added.clear()
    }

    private fun piece(e: Engine, size: Float, at: Vector3f) {
        val (p, n, i) = cube(size)
        val pool = RuntimeMeshPool.shared
        val part = pool.upload(p, n, FloatArray(p.size / 3 * 2), i, Material(baseColor = Vector4f(1f, 0.05f, 0.05f, 1f), roughnessFactor = 0.8f))
        val go = GameObject("Piece").addComponent(Transform(at)).addComponent(RenderComponent(pool.model(listOf(part))))
        checkNotNull(e.sceneManager.currentScene).addChild(go)
        added += go
    }

    private val eye = Vector3f(0f, 1.5f, 6f)
    private val target = Vector3f(0f, 1f, 0f)

    private val views = listOf(
        ParityView("without", MAIN, geometry) { e -> clean(); e.look(eye, target) },
        ParityView("piece", MAIN, geometry) { e -> clean(); e.look(eye, target); piece(e, 1.2f, Vector3f(0f, 1f, 2f)) },
        ParityView("reused", MAIN, geometry) { e ->
            val created = RuntimeMeshPool.shared.buffersCreated
            clean() // the first piece goes back to the pool
            e.look(eye, target)
            piece(e, 0.6f, Vector3f(-1f, 1f, 2f))
            reused = RuntimeMeshPool.shared.buffersCreated == created
        },
    )

    @Test
    fun RuntimeCube_Draws_AndItsBuffersAreReused() {
        assumeTrue(glfwInit(), "no GLFW")
        val frames = BackendParityHarness(File("build/ren72"), WIDTH, HEIGHT).renderAll({ OpenGlDevice.create() }, gl = true, views)
        File("build/ren72").mkdirs()
        for ((name, f) in frames) {
            val image = java.awt.image.BufferedImage(WIDTH, HEIGHT, java.awt.image.BufferedImage.TYPE_INT_RGB)
            for (y in 0 until HEIGHT) for (x in 0 until WIDTH) {
                val o = ((HEIGHT - 1 - y) * WIDTH + x) * 4
                image.setRGB(x, y, ((f[o].toInt() and 255) shl 16) or ((f[o + 1].toInt() and 255) shl 8) or (f[o + 2].toInt() and 255))
            }
            javax.imageio.ImageIO.write(image, "png", File("build/ren72/$name.png"))
        }
        fun red(name: String): Int {
            val f = frames.getValue(name)
            var n = 0
            for (p in 0 until WIDTH * HEIGHT) {
                val r = f[p * 4].toInt() and 255; val g = f[p * 4 + 1].toInt() and 255; val b = f[p * 4 + 2].toInt() and 255
                if (r > g + 60 && r > b + 60) n++
            }
            return n
        }
        val without = red("without"); val piece = red("piece"); val small = red("reused")
        println("REN-72 red pixels: without $without, piece $piece, reused smaller piece $small")
        assertTrue(piece > without + WIDTH * HEIGHT / 50, "the runtime cube draws: $piece")
        assertTrue(small > without + WIDTH * HEIGHT / 400 && small < piece, "the reused buffers draw the new, smaller cube: $small")
        assertTrue(reused, "the second piece reused the first piece's buffers")
        assertEquals(0, RuntimeMeshPool.shared.liveCount, "the engine's teardown freed every runtime mesh")
    }

    private companion object {
        const val WIDTH = 1280
        const val HEIGHT = 720
    }
}
