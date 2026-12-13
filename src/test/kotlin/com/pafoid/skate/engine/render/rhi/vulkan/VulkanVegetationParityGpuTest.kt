package com.pafoid.skate.engine.render.rhi.vulkan

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.foliage.FoliageAssets
import com.pafoid.skate.engine.assets.foliage.FoliageImpostors
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.FoliageLayer
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.MAIN
import com.pafoid.skate.engine.render.vegetation.FoliageKind
import com.pafoid.skate.engine.render.vegetation.FoliageLod
import com.pafoid.skate.engine.render.vegetation.FoliageType
import com.pafoid.skate.engine.render.vegetation.FoliageWind
import com.pafoid.skate.engine.render.vegetation.FoliageWindProfile
import com.pafoid.skate.engine.render.vegetation.ImpostorFrame
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs

/**
 * Vegetation on both backends: instanced grass with wind, a MESH patch of cubes, the bundled round trees and
 * trees drawn only as impostors (INSTANCED + IMPOSTOR) from an atlas each backend bakes itself.
 *
 * Driving state, asserted equal before the pixels: per view, a hash of every placed instance record and the instances
 * the vegetation pass drew; and the two baked atlases, texel by texel.
 */
@GpuTest
class VulkanVegetationParityGpuTest {
    private val dir = File("build/vk15").absoluteFile.also { it.mkdirs() }
    private val passes = { pass: String -> pass == "GeometryPass" || pass == "VegetationPass" }
    private val added = ArrayList<GameObject>()
    private val patches = ArrayList<FoliageComponent>()
    private var backend = "gl"

    /** Per backend: per view, (placement hash, instances placed, instances drawn by the pass). */
    private val states = ArrayList<List<Triple<Int, Int, Int>>>()
    private var viewStates = ArrayList<Triple<Int, Int, Int>>()
    private val baked = ArrayList<Boolean>()

    private val cubeType: File = File(dir, "cube.skfoliage").also {
        it.writeText(FoliageType(kind = FoliageKind.MESH, lods = listOf(FoliageLod(EngineDefaults.Models.CUBE, 0.05f)), wind = FoliageWind(FoliageWindProfile.TREE)).toJson())
    }

    private fun atlas(b: String) = File(dir, "tree_round-$b.impostor.png")

    private fun clean() {
        for (go in added) go.parent?.removeChild(go)
        added.clear()
        patches.clear()
    }

    private fun patch(e: Engine, layer: FoliageLayer, size: Float) {
        val foliage = FoliageComponent(areaSizeX = size, areaSizeZ = size, layers = mutableListOf(layer))
        val go = GameObject("Patch").addComponent(Transform(Vector3f())).addComponent(foliage)
        checkNotNull(e.sceneManager.currentScene).addChild(go)
        added += go
        patches += foliage
    }

    private fun placementHash(): Int {
        var h = 17
        for (p in patches) for (cell in p.runtime.cells) {
            h = h * 31 + cell.cx; h = h * 31 + cell.cz
            for (layer in cell.layers) {
                h = h * 31 + layer.count
                for (i in 0 until layer.count) {
                    h = h * 31 + layer.x(i).toRawBits(); h = h * 31 + layer.y(i).toRawBits(); h = h * 31 + layer.z(i).toRawBits()
                    h = h * 31 + layer.random(i).toRawBits()
                }
            }
        }
        return h
    }

    private fun placed() = patches.sumOf { p -> p.runtime.cells.sumOf { it.instanceCount } }

    /**
     * Placement runs in FoliageSystem: frames until the placed set is the same for 10 frames in a row (the identity of
     * the instances, not only their count), so both backends compare the same patch.
     */
    private fun Engine.settle() {
        var last = placementHash(); var stable = 0
        for (frame in 0 until 240) {
            update(1f / 60f)
            val h = placementHash()
            if (h == last && placed() > 0) stable++ else stable = 0
            last = h
            if (stable >= 10) return
        }
        check(patches.isEmpty()) { "the foliage placement never settled" }
    }

    /** The previous view's state, read at the next view's setup: by then its frames have been drawn. */
    private fun record() {
        viewStates += Triple(placementHash(), placed(), EngineStats.foliageInstances.get())
    }

    private val eye = Vector3f(0f, 2.5f, 7f)
    private val target = Vector3f(0f, 0f, 0f)
    private val treeEye = Vector3f(0f, 3f, 12f)
    private val treeTarget = Vector3f(0f, 2f, 0f)

    private val views = listOf(
        ParityView("bare", MAIN, passes) { e -> clean(); e.look(eye, target) },
        ParityView("grass", MAIN, passes) { e ->
            record(); clean(); e.look(eye, target)
            patch(e, FoliageLayer(densityPer100m2 = 400f, minSpacing = 0.5f), 8f)
            e.settle()
        },
        ParityView("cubes", MAIN, passes) { e ->
            record(); clean(); e.look(eye, target)
            patch(e, FoliageLayer(foliageType = cubeType.path, densityPer100m2 = 8f, minSpacing = 2.5f, scaleMin = 0.8f, scaleMax = 0.8f), 6f)
            e.settle()
        },
        ParityView("round-trees", MAIN, passes) { e ->
            record(); clean(); e.look(treeEye, treeTarget)
            patch(e, FoliageLayer(foliageType = EngineDefaults.Foliage.TREE_ROUND, densityPer100m2 = 6f, minSpacing = 3f), 8f)
            e.settle()
        },
        ParityView("impostor-trees", MAIN, passes) { e ->
            record(); clean(); e.look(treeEye, treeTarget)
            // The round tree's last LOD baked on this backend; the only mesh LOD is never chosen, so every tree is an impostor
            val type = checkNotNull(FoliageAssets.get(EngineDefaults.Foliage.TREE_ROUND, e.assetsManager.paths))
            val baker = checkNotNull(FoliageImpostors.baker) { "the render module registers the baker" }
            baked += baker.bake(type, atlas(backend))
            val far = File(dir, "tree_far-$backend.skfoliage")
            far.writeText(type.copy(lods = listOf(type.effectiveLods().last().copy(minScreenSize = 100f)), impostor = atlas(backend).path, cullScreenSize = 0.0005f).toJson())
            patch(e, FoliageLayer(foliageType = far.path, densityPer100m2 = 6f, minSpacing = 3f), 8f)
            e.settle()
        },
    )

    private val last = ParityView("record", MAIN, passes) { e ->
        record(); clean()
        states += viewStates
        viewStates = ArrayList()
    }

    @Test
    fun Vegetation_EveryView_VulkanMatchesOpenGl() {
        assumeTrue(RhiBackend.selected() == RhiBackend.VULKAN, "Vulkan is opt-in: set SKATE_RHI=vulkan")
        assumeTrue(glfwInit(), "no GLFW")
        assumeTrue(runCatching { VulkanDevice.create().close() }.isSuccess, "no Vulkan driver")
        val errorsBefore = VulkanDevice.validationErrors
        val harness = BackendParityHarness(dir)
        FoliageAssets.clear()
        val gl = harness.renderAll({ OpenGlDevice.create() }, gl = true, views + last)
        backend = "vulkan"
        FoliageAssets.clear()
        val vk = harness.renderAll({ VulkanDevice.create() }, gl = false, views + last)

        println("VK-15 per view (grass .. impostor-trees): (placement hash, placed, drawn), gl then vulkan: $states")
        assertEquals(2, states.size, "both backends recorded their state")
        assertEquals(states[0], states[1], "the same instances were placed and drawn on both backends")
        for ((i, s) in states[0].drop(1).withIndex()) assertTrue(s.second > 0 && s.third > 0, "view ${views[i + 1].name} places and draws: $s")

        assertEquals(listOf(true, true), baked, "the atlas was baked on both backends")
        val a = checkNotNull(ImageIO.read(atlas("gl"))); val b = checkNotNull(ImageIO.read(atlas("vulkan")))
        assertTrue(a.width == ImpostorFrame.TILE * ImpostorFrame.VIEWS && a.height == ImpostorFrame.TILE * 2, "atlas ${a.width} x ${a.height}")
        assertEquals(a.width to a.height, b.width to b.height, "same atlas size")
        var coverage = 0; var sum = 0L; var within = 0; var worst = 0
        val texels = a.width * a.height
        for (y in 0 until a.height) for (x in 0 until a.width) {
            val p = a.getRGB(x, y); val q = b.getRGB(x, y)
            if (((p ushr 24) > 128) != ((q ushr 24) > 128)) coverage++
            val d = (0 until 4).maxOf { c -> abs(((p ushr (c * 8)) and 255) - ((q ushr (c * 8)) and 255)) }
            sum += d; if (d <= 2) within++; worst = maxOf(worst, d)
        }
        val atlasReport = "atlas: coverage differs on %d of %d texels, mean %.3f, %.3f%% within 2, max %d".format(coverage, texels, sum.toDouble() / texels, 100.0 * within / texels, worst)
        println("VK-15 $atlasReport")
        // Rasterization may differ on a silhouette edge; the tile is the same tree seen from the same 16 cameras
        assertTrue(coverage <= texels / 1000, "the atlases cover the same texels: $atlasReport")
        assertTrue(sum.toDouble() / texels <= 0.25 && within >= texels * 0.999, "the atlases match: $atlasReport")

        val (report, failures) = harness.compare("VK-15 vegetation parity", views, gl, vk) { VulkanGeometryParityGpuTest.TOLERANCE }
        File(dir, "report.txt").appendText("$atlasReport\n")
        assertTrue(failures.isEmpty(), "views outside tolerance: $failures\n$report")
        assertTrue(VulkanDevice.validationErrors == errorsBefore, "Vulkan validation errors (see the skate.rhi.vulkan log)")
    }
}
