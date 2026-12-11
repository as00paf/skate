package com.pafoid.skate.engine.render.rhi.vulkan

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.material.CompositeLayer
import com.pafoid.skate.engine.render.material.TextureComposite
import com.pafoid.skate.engine.render.renderer.RenderTraversal
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.MAIN
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector2f
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * VK-14 (REN-32 on Vulkan): SkinnedClothesGpuTest's views on the main scene's animated skater, geometry pass only, match
 * OpenGL: the posed skater, all its parts hidden, a red jacket child skinned by the skater's skeleton, the same mesh
 * beside it in bind pose, and the skater with a composited skin texture (white base, then a green layer over the
 * lower half of UV space).
 *
 * The composite is baked by `TextureCompositor` (`texture_composite.glsl` through SPIR-V) into an offscreen target that
 * the geometry pass then samples. Before the pixels, the driving state must match: the number of bakes per view, and
 * the baked 8x8 composite read back from its target in GL row order (row 0 = v 0, green; the top rows white), which
 * pins the target's UV orientation independently of the skater's UV layout. Opt-in (`SKATE_RHI=vulkan`), GPU-only.
 * Writes `build/vk14/<view>-{gl,vulkan,diff}.png` and `build/vk14/report.txt`.
 */
@GpuTest
class VulkanSkinnedClothesParityGpuTest {
    private val geometry = { pass: String -> pass == "GeometryPass" || pass == "TransparentPass" }

    /** Per backend (gl first): bakes counted while each view settled, then the tattoo composite's RGBA8 texels. */
    private val bakes = ArrayList<List<Int>>()
    private val composites = ArrayList<ByteArray>()
    private var bakesBefore = 0
    private var composite: TextureComposite? = null

    /** The harness keeps one engine for every view: each view starts from the skater as the warm-up left it. */
    private var original: Material? = null
    private val added = ArrayList<GameObject>()
    private var viewBakes = ArrayList<Int>()

    private fun Engine.skater(): GameObject {
        val scene = checkNotNull(sceneManager.currentScene)
        var found: GameObject? = null
        RenderTraversal.forEachRendered(scene) { if (found == null && it.getComponent<SkeletonComponent>() != null) found = it }
        return checkNotNull(found) { "no skater" }
    }

    private fun Engine.frameSkater(): GameObject {
        val skater = skater()
        val p = skater.getComponent<Transform>()!!.worldMatrix.getTranslation(Vector3f())
        look(Vector3f(p).add(1.6f, 1.4f, 2.2f), Vector3f(p).add(0f, 1f, 0f))
        return skater
    }

    private fun Engine.hideSkater(skater: GameObject) {
        val rc = skater.getComponent<RenderComponent>()!!
        rc.hiddenParts += rc.model!!.mesh.map { it.name }
    }

    /** Counts the bakes the previous view's frames ran, then puts the skater back. */
    private fun Engine.reset(): GameObject {
        viewBakes += EngineStats.textureComposites.get() - bakesBefore
        bakesBefore = EngineStats.textureComposites.get()
        val skater = frameSkater()
        val rc = skater.getComponent<RenderComponent>()!!
        rc.hiddenParts.clear()
        rc.material = original
        for (go in added) go.parent?.removeChild(go)
        added.clear()
        return skater
    }

    private fun red() = Material(baseColor = Vector4f(1f, 0.02f, 0.02f, 1f), roughnessFactor = 0.9f)

    private fun texture(size: Int, rgba: (x: Int, y: Int) -> Int): Texture {
        val d = RhiContext.require()
        val data = ByteBuffer.allocateDirect(size * size * 4).order(ByteOrder.nativeOrder())
        for (y in 0 until size) for (x in 0 until size) data.putInt((y * size + x) * 4, Integer.reverseBytes(rgba(x, y)))
        val t = d.createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, size, size))
        t.upload(0, 0, data)
        return Texture(width = size, height = size, channels = 4).apply { rhi = t; texId = t.nativeHandle.toInt() }
    }

    private fun Engine.tattooed(layers: Boolean) {
        val skater = reset()
        val white = texture(SIZE) { _, _ -> 0xF0F0F0FF.toInt() }
        val green = texture(SIZE) { _, _ -> 0x00E000FF }
        val c = TextureComposite().also { composite = it }
        c.set(white, if (layers) listOf(CompositeLayer(green, Vector2f(0f, 0f), Vector2f(1f, 0.5f))) else emptyList())
        skater.getComponent<RenderComponent>()!!.material = Material(baseColorTexture = c.texture)
    }

    /** Reads the last composite back from its target (GL row order), then records the view bakes of this backend. */
    private fun Engine.record() {
        reset()
        val c = checkNotNull(composite) { "no composite" }
        check(c.ready) { "the composite was never baked" }
        val pixels = ByteBuffer.allocateDirect(SIZE * SIZE * 4)
        RhiContext.require().readPixels(c.target, 0, IntRect(0, 0, SIZE, SIZE), PixelFormat.RGBA8, pixels)
        composites += ByteArray(pixels.capacity()).also { pixels.get(it) }
        c.release()
        bakes += viewBakes
        viewBakes = ArrayList()
    }

    private val views = listOf(
        ParityView("warmup", MAIN, geometry) { e ->
            original = e.skater().getComponent<RenderComponent>()!!.material
            bakesBefore = EngineStats.textureComposites.get()
            e.frameSkater()
            e.animate()
        },
        ParityView("skater", MAIN, geometry) { e -> e.reset() },
        ParityView("hidden", MAIN, geometry) { e -> e.hideSkater(e.reset()) },
        ParityView("jacket", MAIN, geometry) { e ->
            val skater = e.reset()
            e.hideSkater(skater)
            val jacket = GameObject("Equip:TORSO").addComponent(Transform()).addComponent(RenderComponent(skater.getComponent<RenderComponent>()!!.model, red()))
            skater.addChild(jacket)
            added += jacket
            TransformSystem().updateTransform(jacket.getComponent<Transform>()!!)
        },
        ParityView("bind", MAIN, geometry) { e ->
            val skater = e.reset()
            e.hideSkater(skater)
            val t = skater.getComponent<Transform>()!!
            val mannequin = GameObject("Mannequin")
                .addComponent(Transform(Vector3f(t.translation), Vector3f(t.scale), Vector3f(t.rotation)))
                .addComponent(RenderComponent(skater.getComponent<RenderComponent>()!!.model, red()))
            (skater.parent ?: checkNotNull(e.sceneManager.currentScene)).addChild(mannequin)
            added += mannequin
            TransformSystem().updateTransform(mannequin.getComponent<Transform>()!!)
        },
        ParityView("white", MAIN, geometry) { e -> e.tattooed(layers = false) },
        ParityView("tattoo", MAIN, geometry) { e -> e.tattooed(layers = true) },
    )

    /** Records the tattoo view's state; renders a frame nobody compares. */
    private val last = ParityView("record", MAIN, geometry) { e -> e.record() }

    @Test
    fun SkinnedClothesAndComposites_EveryView_VulkanMatchesOpenGl() {
        assumeTrue(RhiBackend.selected() == RhiBackend.VULKAN, "Vulkan is opt-in: set SKATE_RHI=vulkan")
        assumeTrue(glfwInit(), "no GLFW")
        assumeTrue(runCatching { VulkanDevice.create().close() }.isSuccess, "no Vulkan driver")
        val errorsBefore = VulkanDevice.validationErrors
        val harness = BackendParityHarness(File("build/vk14"))
        val gl = harness.renderAll({ OpenGlDevice.create() }, gl = true, views + last)
        val vk = harness.renderAll({ VulkanDevice.create() }, gl = false, views + last)

        println("VK-14 bakes per view after the warm-up (skater .. tattoo), gl then vulkan: $bakes")
        assertEquals(2, bakes.size, "both backends recorded their bakes")
        assertEquals(bakes[0], bakes[1], "the same composites were baked on both backends")
        assertEquals(listOf(0, 0, 0, 0, 0, 1, 1), bakes[0], "one bake each for the white and the tattoo views")

        val (glTexels, vkTexels) = composites
        fun row(f: ByteArray, y: Int) = (0 until SIZE).map { x -> (0..2).map { c -> f[(y * SIZE + x) * 4 + c].toInt() and 255 } }
        assertTrue(row(glTexels, 0).all { (r, g, b) -> g > 200 && r < 40 && b < 40 }, "GL: row 0 (v 0) is the green layer: ${row(glTexels, 0)}")
        assertTrue(row(glTexels, SIZE - 1).all { (r, g, b) -> r > 200 && g > 200 && b > 200 }, "GL: the top row is the white base")
        assertArrayEquals(glTexels, vkTexels, "the baked composite has the same texels in the same rows on Vulkan")

        val (report, failures) = harness.compare("VK-14 skinned clothes and texture composite parity", views.drop(1), gl, vk) { VulkanGeometryParityGpuTest.TOLERANCE }
        assertTrue(failures.isEmpty(), "views outside tolerance: $failures\n$report")
        assertTrue(VulkanDevice.validationErrors == errorsBefore, "Vulkan validation errors (see the skate.rhi.vulkan log)")
    }

    private companion object {
        const val SIZE = 8
    }
}
