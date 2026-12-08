package com.pafoid.skate.engine.render.vegetation

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.foliage.FoliageAssets
import com.pafoid.skate.engine.assets.foliage.FoliageImpostors
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.FoliageLayer
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.MAIN
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs

/**
 * REN-38 slice 38d (REN-29 task 11, §4.3) and the AST-65 tint fix, in the main scene with the GL backend:
 * - the bundled round tree (TREE wind weights in its vertex colours) draws lit, not black;
 * - `ImpostorBaker` (registered as `FoliageImpostors.baker`) bakes its atlas: 8 views of albedo + alpha over normals;
 * - a patch whose only LOD is that impostor draws camera-facing trees.
 * Writes `build/ren38/<view>.png` and `build/ren38/tree_round.impostor.png`.
 */
@GpuTest
class ImpostorGpuTest {
    private val dir = File("build/ren38").absoluteFile.also { it.mkdirs() }
    private val atlasFile = File(dir, "tree_round.impostor.png")
    private val farType = File(dir, "tree_far.skfoliage")
    private val passes = { pass: String -> pass == "GeometryPass" || pass == "VegetationPass" }
    private val added = ArrayList<GameObject>()
    private var baked = false

    private fun clean() {
        for (go in added) go.parent?.removeChild(go)
        added.clear()
    }

    private fun patch(e: Engine, type: String, size: Float, at: Vector3f, density: Float, spacing: Float) {
        val foliage = FoliageComponent(areaSizeX = size, areaSizeZ = size, layers = mutableListOf(FoliageLayer(foliageType = type, densityPer100m2 = density, minSpacing = spacing)))
        val go = GameObject("Patch").addComponent(Transform(at)).addComponent(foliage)
        checkNotNull(e.sceneManager.currentScene).addChild(go)
        added += go
    }

    private val eye = Vector3f(0f, 3f, 12f)
    private val target = Vector3f(0f, 2f, 0f)

    private val views = listOf(
        ParityView("impostor-bare", MAIN, passes) { e -> clean(); e.look(eye, target) },
        ParityView("round-trees", MAIN, passes) { e ->
            clean(); e.look(eye, target)
            patch(e, EngineDefaults.Foliage.TREE_ROUND, 8f, Vector3f(), density = 6f, spacing = 3f)
        },
        ParityView("impostor-trees", MAIN, passes) { e ->
            clean(); e.look(eye, target)
            // Bake the round tree's last LOD, then a type whose only mesh LOD is never chosen: every tree is an impostor
            val type = checkNotNull(FoliageAssets.get(EngineDefaults.Foliage.TREE_ROUND, e.assetsManager.paths))
            val baker = checkNotNull(FoliageImpostors.baker) { "the render module registers the baker" }
            baked = baker.bake(type, atlasFile)
            farType.writeText(type.copy(lods = listOf(type.effectiveLods().last().copy(minScreenSize = 100f)), impostor = atlasFile.path, cullScreenSize = 0.0005f).toJson())
            patch(e, farType.path, 8f, Vector3f(), density = 6f, spacing = 3f)
        },
    )

    @Test
    fun TreesDrawLit_AndImpostorsBakeAndDraw() {
        assumeTrue(glfwInit(), "no GLFW")
        val frames = BackendParityHarness(dir, WIDTH, HEIGHT).renderAll({ OpenGlDevice.create() }, gl = true, views)
        for ((name, f) in frames) {
            val image = BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB)
            for (y in 0 until HEIGHT) for (x in 0 until WIDTH) {
                val o = ((HEIGHT - 1 - y) * WIDTH + x) * 4
                image.setRGB(x, y, ((f[o].toInt() and 255) shl 16) or ((f[o + 1].toInt() and 255) shl 8) or (f[o + 2].toInt() and 255))
            }
            ImageIO.write(image, "png", File(dir, "$name.png"))
        }
        /** Pixels that differ from the bare view, and how many of them are near black. */
        fun changed(name: String): Pair<Int, Int> {
            val x = frames.getValue("impostor-bare"); val y = frames.getValue(name)
            var n = 0; var dark = 0
            for (p in 0 until WIDTH * HEIGHT) {
                val d = (0 until 3).maxOf { c -> abs((x[p * 4 + c].toInt() and 255) - (y[p * 4 + c].toInt() and 255)) }
                if (d <= 30) continue
                n++
                if ((0 until 3).maxOf { c -> y[p * 4 + c].toInt() and 255 } < 24) dark++
            }
            return n to dark
        }
        val (trees, darkTrees) = changed("round-trees")
        val (impostors, darkImpostors) = changed("impostor-trees")
        println("REN-38 38d: round trees $trees px ($darkTrees near black); impostors $impostors px ($darkImpostors near black)")
        assertTrue(trees > WIDTH * HEIGHT / 200, "the round trees draw: $trees")
        assertTrue(darkTrees < trees / 10, "lit bark and leaves, not black (TREE vertex colours are wind weights): $darkTrees of $trees")

        assertTrue(baked, "the atlas was baked")
        val atlas: BufferedImage = checkNotNull(ImageIO.read(atlasFile)) { "no atlas" }
        val tile = ImpostorFrame.TILE
        assertTrue(atlas.width == tile * ImpostorFrame.VIEWS && atlas.height == tile * 2, "atlas ${atlas.width} × ${atlas.height}")
        for (view in 0 until ImpostorFrame.VIEWS) {
            var covered = 0; var upward = 0; var normals = 0
            for (y in 0 until tile) for (x in 0 until tile) {
                val c = atlas.getRGB(view * tile + x, y)
                if ((c ushr 24) > 128) covered++
                val n = atlas.getRGB(view * tile + x, tile + y)
                if ((n ushr 24) > 128) { normals++; if (((n shr 8) and 255) > 160) upward++ }
            }
            assertTrue(covered > tile * tile / 20, "view $view covers its tile: $covered")
            assertTrue(abs(normals - covered) <= covered / 20, "view $view: normals where albedo ($normals vs $covered)")
            assertTrue(upward > 0, "view $view: the canopy top faces up")
        }
        assertTrue(impostors > WIDTH * HEIGHT / 400, "the impostor trees draw: $impostors")
        assertTrue(darkImpostors < impostors / 10, "impostors are lit: $darkImpostors of $impostors")
    }

    private companion object {
        const val WIDTH = 1280
        const val HEIGHT = 720
    }
}
