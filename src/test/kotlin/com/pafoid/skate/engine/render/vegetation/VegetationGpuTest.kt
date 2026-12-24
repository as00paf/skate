package com.pafoid.skate.engine.render.vegetation

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.FoliageLayer
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.MAIN
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.environment
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.engine.render.rhi.vulkan.outdoors
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File
import kotlin.math.abs

/**
 * Grass and a MESH patch placed by `FoliageSystem` in the main scene and drawn with the INSTANCED + WIND shader. Writes
 * `build/ren38/<view>.png`.
 */
@GpuTest
class VegetationGpuTest {
    private val passes = { pass: String -> pass == "GeometryPass" || pass == "VegetationPass" }
    private val added = ArrayList<GameObject>()
    private var grassInstances = 0
    private var trees: FoliageComponent? = null

    private val treeType: File = File("build/ren38/tree.skfoliage").absoluteFile.also { f ->
        f.parentFile.mkdirs()
        f.writeText(FoliageType(kind = FoliageKind.MESH, lods = listOf(FoliageLod(EngineDefaults.Models.CUBE, 0.05f)), wind = FoliageWind(FoliageWindProfile.TREE)).toJson())
    }

    private fun clean() {
        for (go in added) go.parent?.removeChild(go)
        added.clear()
    }

    private fun patch(e: Engine, layer: FoliageLayer, size: Float, at: Vector3f): FoliageComponent {
        val foliage = FoliageComponent(areaSizeX = size, areaSizeZ = size, layers = mutableListOf(layer))
        val go = GameObject("Patch").addComponent(Transform(at)).addComponent(foliage)
        checkNotNull(e.sceneManager.currentScene).addChild(go)
        added += go
        return foliage
    }

    private val eye = Vector3f(0f, 2.5f, 7f)
    private val target = Vector3f(0f, 0f, 0f)

    private val views = listOf(
        ParityView("bare", MAIN, passes) { e -> clean(); e.look(eye, target) },
        ParityView("grass", MAIN, passes) { e ->
            clean(); e.look(eye, target)
            patch(e, FoliageLayer(densityPer100m2 = 400f, minSpacing = 0.5f), 8f, Vector3f())
        },
        ParityView("grass-count", MAIN, passes) { e ->
            // The previous view's patch, placed and drawn by now
            grassInstances = EngineStats.foliageInstances.get()
            e.look(eye, target)
        },
        ParityView("trees", MAIN, passes) { e ->
            clean(); e.look(eye, target)
            trees = patch(e, FoliageLayer(foliageType = treeType.path, densityPer100m2 = 8f, minSpacing = 2.5f, scaleMin = 0.8f, scaleMax = 0.8f), 6f, Vector3f())
        },
    )

    private val lawnEye = Vector3f(0f, 0.9f, 3.4f)
    private val lawnTarget = Vector3f(0f, 0.25f, 0f)
    private var lawn: FoliageComponent? = null

    private fun blow(e: Engine, speed: Float) {
        checkNotNull(e.environment()) { "no wind" }.apply { windSpeed = speed; windDirection = 90f }
    }

    private fun settle(e: Engine) {
        val patch = checkNotNull(lawn)
        repeat(SETTLE_FRAMES) {
            e.update(0f)
            if (patch.runtime.instanceCount > 0) return
            Thread.sleep(SETTLE_SLEEP_MS)
        }
        error("the lawn was never placed")
    }

    private val windViews = listOf(
        ParityView("lawn-bare", MAIN, passes) { e -> clean(); e.outdoors(); e.look(lawnEye, lawnTarget) },
        ParityView("lawn-wind-4", MAIN, passes) { e ->
            e.outdoors()
            lawn = patch(e, FoliageLayer(densityPer100m2 = 400f, minSpacing = 0.5f), 4f, Vector3f())
            blow(e, 4f)
            settle(e)
        },
        ParityView("lawn-wind-16", MAIN, passes) { e -> e.outdoors(); blow(e, 16f) },
    )

    @Test
    fun GrassAndTrees_DrawInstanced_InTheMainScene() {
        assumeTrue(glfwInit(), "no GLFW")
        val harness = BackendParityHarness(File("build/ren38"), WIDTH, HEIGHT)
        val frames = harness.renderAll({ OpenGlDevice.create() }, gl = true, views + windViews)
        for ((name, f) in frames) {
            val image = java.awt.image.BufferedImage(WIDTH, HEIGHT, java.awt.image.BufferedImage.TYPE_INT_RGB)
            for (y in 0 until HEIGHT) for (x in 0 until WIDTH) {
                val o = ((HEIGHT - 1 - y) * WIDTH + x) * 4
                image.setRGB(x, y, ((f[o].toInt() and 255) shl 16) or ((f[o + 1].toInt() and 255) shl 8) or (f[o + 2].toInt() and 255))
            }
            javax.imageio.ImageIO.write(image, "png", File("build/ren38/$name.png"))
        }
        fun green(name: String): Int {
            val f = frames.getValue(name)
            var n = 0
            for (p in 0 until WIDTH * HEIGHT) {
                val r = f[p * 4].toInt() and 255; val g = f[p * 4 + 1].toInt() and 255; val b = f[p * 4 + 2].toInt() and 255
                if (g > r + 10 && g > b + 15) n++
            }
            return n
        }
        fun changed(a: String, b: String): Int {
            val x = frames.getValue(a); val y = frames.getValue(b)
            var n = 0
            for (p in 0 until WIDTH * HEIGHT) {
                val d = (0 until 3).maxOf { c -> abs((x[p * 4 + c].toInt() and 255) - (y[p * 4 + c].toInt() and 255)) }
                if (d > 30) n++
            }
            return n
        }
        val bare = green("bare"); val grass = green("grass"); val treePixels = changed("bare", "trees")
        val treeInstances = trees?.runtime?.instanceCount ?: 0
        println("REN-38 green pixels: bare $bare, grass $grass (instances drawn $grassInstances); tree pixels changed $treePixels ($treeInstances trees)")
        assertTrue(grass > bare + WIDTH * HEIGHT / 50, "the grass patch draws: $grass")
        assertTrue(grassInstances >= 200, "8 × 8 m at 4 per m²: $grassInstances")
        assertTrue(treeInstances in 2..16, "trees placed: $treeInstances")
        assertTrue(treePixels > WIDTH * HEIGHT / 100, "the tree patch draws: $treePixels")
        val breeze = changed("lawn-bare", "lawn-wind-4")
        val storm = changed("lawn-bare", "lawn-wind-16")
        println("grass pixels at wind 4: $breeze, at wind 16: $storm")
        assertTrue(breeze > WIDTH * HEIGHT / 50, "the lawn draws in a breeze: $breeze")
        assertTrue(storm > breeze * 3 / 4, "the lawn stays visible in a storm: $storm of $breeze pixels")
    }

    private companion object {
        const val WIDTH = 1280
        const val HEIGHT = 720
        const val SETTLE_FRAMES = 200
        const val SETTLE_SLEEP_MS = 10L
    }
}
