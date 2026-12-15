package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.environment.OceanRuntime
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.SHOWCASE
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.engine.terrain.SHOWCASE_DROP_START
import com.pafoid.skate.engine.terrain.SHOWCASE_SHELF_START
import com.pafoid.skate.engine.terrain.TerrainRecipe
import com.pafoid.skate.engine.terrain.TerrainStep
import com.pafoid.skate.testing.GpuTest
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File
import kotlin.math.abs

/**
 * The showcase island seen from above, with the old flat shelf and with the shelf that drops before the terrain's
 * edge. With the drop, the water just inside the square edge looks like the open sea just outside it (no surf outlines
 * the terrain), while the beaches keep their shallow band. Writes `build/showcase-shelf/{flat,sloped}.png`.
 */
@GpuTest
class FeatureShowcaseShelfGpuTest {
    private val passes = { pass: String -> pass == "GeometryPass" || pass == "TerrainPass" || pass == "WaterPass" }
    private val dir = File("build/showcase-shelf").absoluteFile.also { it.mkdirs() }
    private val center = FeatureShowcase.ISLAND_CENTER
    private val eye = Vector3f(center.x, 150f, center.z + 0.01f)
    private val viewProjection = Matrix4f()
    /** The island's ground height at island-local (x, z), as built for the last view. */
    private var ground: (Float, Float) -> Float = { _, _ -> 0f }

    private fun Engine.island() = sceneManager.currentScene!!.findFirstByName(FeatureShowcase.ISLAND)!!

    /** Swaps the island's recipe, rebuilds it and waits for the sea's shore mask, then looks straight down. */
    private fun Engine.useRecipe(recipe: TerrainRecipe) {
        val scene = sceneManager.currentScene!!
        scene.findFirstByName(FeatureShowcase.OCEAN)!!.getComponent<OceanComponent>()!!.let { ocean ->
            val terrain = island().getComponent<TerrainComponent>()!!
            terrain.recipe = recipe
            // TerrainSystem rebuilds the chunks once the edit has settled (its debounce)
            var frames = 0
            while (terrain.runtime.key?.recipe != recipe) {
                check(++frames <= 600) { "the island was not rebuilt with the new recipe" }
                update(1f / 60f)
            }
            ocean.runtime.refresh(ocean, OceanRuntime.findTerrain(scene), scene.getComponent<EnvironmentComponent>())
            checkNotNull(ocean.runtime.awaitMask()) { "a shore mask over the island" }
        }
        look(eye, center)
    }

    @Test
    fun TheShelfDropsBeforeTheEdge_SoNoSurfOutlinesTheTerrain() {
        assumeTrue(glfwInit(), "no GLFW")
        val sloped = TerrainRecipe(com.pafoid.skate.engine.terrain.TerrainPreset.SHOWCASE_ISLAND.recipe().steps)
        val flat = TerrainRecipe(sloped.steps.filterNot { it is TerrainStep.Falloff && (it.inner == SHOWCASE_SHELF_START || it.inner == SHOWCASE_DROP_START) }
            .map { if (it is TerrainStep.Clamp) TerrainStep.Clamp(-0.08f, it.max) else it })
        val views = listOf(
            ParityView("flat", SHOWCASE, passes) { it.useRecipe(flat) },
            ParityView("sloped", SHOWCASE, passes) { it.useRecipe(sloped) },
            ParityView("probe", SHOWCASE, passes) { e ->
                val cam = e.cameraManager.camera
                viewProjection.set(cam.projection).mul(cam.view)
                ground = e.island().getComponent<TerrainComponent>()!!.runtime.heightField!!::heightAt
            },
        )
        val frames = BackendParityHarness(dir).renderAll({ OpenGlDevice.create() }, gl = true, views)
        write(frames.getValue("flat"), File(dir, "flat.png"))
        write(frames.getValue("sloped"), File(dir, "sloped.png"))

        val before = edgeContrast(frames.getValue("flat"))
        val after = edgeContrast(frames.getValue("sloped"))
        println("Showcase shelf: colour step across the terrain edge, flat shelf %.1f, sloped shelf %.1f".format(before, after))
        assertTrue(after < before * 0.5, "the sloped shelf hides the square edge: $after vs $before with the flat shelf")
        assertTrue(after < 3.0, "the water at the terrain edge matches the open sea: $after")

        val (surf, sea) = surfAndSea(frames.getValue("sloped"))
        println("Showcase shelf: luma just off the beaches %.1f, open sea %.1f".format(surf, sea))
        assertTrue(surf > sea + 15.0, "the surf still runs along the beaches: $surf vs open sea $sea")
    }

    /** Mean luma 1 m off the coast and 6 m past the terrain edge, along rays from the island's middle. */
    private fun surfAndSea(frame: ByteArray): Pair<Double, Double> {
        val half = FeatureShowcase.island().sizeMetres / 2f
        val y = FeatureShowcase.OCEAN_SEA_LEVEL
        var surf = 0.0; var sea = 0.0; var n = 0
        for (k in 0 until 72) {
            val a = 2.0 * Math.PI * k / 72
            val dx = kotlin.math.cos(a).toFloat(); val dz = kotlin.math.sin(a).toFloat()
            if (dz > 0.5f) continue // toward the showcase floor
            var d = 0f
            while (d < half && ground(dx * d, dz * d) >= y) d += 0.25f
            if (d >= half) continue
            val p = pixel(center.x + dx * (d + 1f), y, center.z + dz * (d + 1f)) ?: continue
            val q = pixel(center.x + dx * (half * 1.45f), y, center.z + dz * (half * 1.45f)) ?: continue
            surf += luma(frame, p); sea += luma(frame, q); n++
        }
        check(n > 30) { "the coast is in view: $n rays" }
        return surf / n to sea / n
    }

    private fun luma(f: ByteArray, o: Int) =
        0.2126 * (f[o].toInt() and 255) + 0.7152 * (f[o + 1].toInt() and 255) + 0.0722 * (f[o + 2].toInt() and 255)

    /**
     * Mean RGB step between the water 2 m inside and 2 m outside the terrain's square edge, along the three sides away
     * from the showcase floor (the fourth side runs under the floor's back edge).
     */
    private fun edgeContrast(frame: ByteArray): Double {
        val half = FeatureShowcase.island().sizeMetres / 2f
        val y = FeatureShowcase.OCEAN_SEA_LEVEL
        var sum = 0.0; var n = 0
        var s = -half + 4f
        while (s <= half - 4f) {
            // (inside, outside) pairs in island-local XZ: -X side, +X side, -Z side
            for ((a, b) in listOf(
                (-half + 2f to s) to (-half - 2f to s),
                (half - 2f to s) to (half + 2f to s),
                (s to -half + 2f) to (s to -half - 2f),
            )) {
                val p = pixel(center.x + a.first, y, center.z + a.second) ?: continue
                val q = pixel(center.x + b.first, y, center.z + b.second) ?: continue
                sum += (0..2).sumOf { c -> abs((frame[p + c].toInt() and 255) - (frame[q + c].toInt() and 255)) } / 3.0
                n++
            }
            s += 1f
        }
        check(n > 100) { "the terrain edge is in view: $n samples" }
        return sum / n
    }

    /** Byte offset of world ([x], [y], [z]) in a GL-order frame, or null off screen. */
    private fun pixel(x: Float, y: Float, z: Float): Int? {
        val clip = viewProjection.transform(Vector4f(x, y, z, 1f))
        if (clip.w <= 0f) return null
        val px = ((clip.x / clip.w + 1f) * 0.5f * W).toInt()
        val py = ((clip.y / clip.w + 1f) * 0.5f * H).toInt()
        if (px !in 0 until W || py !in 0 until H) return null
        return (py * W + px) * 4
    }

    private fun write(f: ByteArray, file: File) {
        val image = java.awt.image.BufferedImage(W, H, java.awt.image.BufferedImage.TYPE_INT_RGB)
        for (y in 0 until H) for (x in 0 until W) {
            val o = ((H - 1 - y) * W + x) * 4
            image.setRGB(x, y, ((f[o].toInt() and 255) shl 16) or ((f[o + 1].toInt() and 255) shl 8) or (f[o + 2].toInt() and 255))
        }
        javax.imageio.ImageIO.write(image, "png", file)
    }

    private companion object {
        const val W = 1280
        const val H = 720
    }
}
