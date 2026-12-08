package com.pafoid.skate.engine.render.renderer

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
import com.pafoid.skate.engine.render.material.CompositeLayer
import com.pafoid.skate.engine.render.material.TextureComposite
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.MAIN
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.animate
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector2f
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * REN-32 (GPL-24 §6.3–6.4) on the main scene's animated skater, geometry pass only:
 * - hiding every part of the skater removes it;
 * - a red jacket child (the skater's own mesh, no skeleton of its own) follows the skater's pose: its silhouette
 *   matches the skater's, while the same mesh outside the skater stays in its bind pose (the control);
 * - a tattoo composited over a white skin texture shows on the skater.
 * Writes `build/ren32/<view>.png`.
 */
@GpuTest
class SkinnedClothesGpuTest {
    private val geometry = { pass: String -> pass == "GeometryPass" || pass == "TransparentPass" }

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
        val names = rc.model!!.mesh.map { it.name }
        check(names.all { it.isNotEmpty() }) { "the skater's parts have no names: $names" }
        rc.hiddenParts += names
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
        val white = texture(8) { _, _ -> 0xF0F0F0FF.toInt() }
        val green = texture(8) { _, _ -> 0x00E000FF }
        val composite = TextureComposite()
        composite.set(white, if (layers) listOf(CompositeLayer(green, Vector2f(0f, 0f), Vector2f(1f, 0.5f))) else emptyList())
        skater.getComponent<RenderComponent>()!!.material = Material(baseColorTexture = composite.texture)
    }

    /** The harness keeps one engine for every view: each view starts from the skater as the warm-up left it. */
    private var original: Material? = null
    private val added = ArrayList<GameObject>()

    private fun Engine.reset(): GameObject {
        val skater = frameSkater()
        val rc = skater.getComponent<RenderComponent>()!!
        rc.hiddenParts.clear()
        rc.material = original
        for (go in added) go.parent?.removeChild(go)
        added.clear()
        return skater
    }

    private val views = listOf(
        // One engine, one pose: the warm-up updates the transforms and poses the skater once (edit mode keeps the pose)
        ParityView("warmup", MAIN, geometry) { e -> original = e.skater().getComponent<RenderComponent>()!!.material; e.frameSkater(); e.animate() },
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
            // The same mesh beside the skater's hierarchy at the same place: no ancestor skeleton, so its bind pose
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

    @Test
    fun JacketFollowsTheSkater_HiddenPartsVanish_TattooShows() {
        assumeTrue(glfwInit(), "no GLFW")
        val harness = BackendParityHarness(File("build/ren32"), WIDTH, HEIGHT)
        val frames = harness.renderAll({ OpenGlDevice.create() }, gl = true, views)
        File("build/ren32").mkdirs()
        for ((name, f) in frames) savePng(name, f, WIDTH, HEIGHT)
        val pixels = frames.getValue("skater").size / 4

        fun mask(a: String, b: String): BooleanArray {
            val fa = frames.getValue(a); val fb = frames.getValue(b)
            return BooleanArray(pixels) { p -> (0 until 3).sumOf { c -> abs((fa[p * 4 + c].toInt() and 255) - (fb[p * 4 + c].toInt() and 255)) } > 24 }
        }
        fun iou(a: BooleanArray, b: BooleanArray): Double {
            var inter = 0; var union = 0
            for (p in 0 until pixels) { if (a[p] && b[p]) inter++; if (a[p] || b[p]) union++ }
            return if (union == 0) 0.0 else inter.toDouble() / union
        }
        fun count(name: String, where: BooleanArray, test: (Int, Int, Int) -> Boolean): Int {
            val f = frames.getValue(name)
            var n = 0
            for (p in 0 until pixels) if (where[p] && test(f[p * 4].toInt() and 255, f[p * 4 + 1].toInt() and 255, f[p * 4 + 2].toInt() and 255)) n++
            return n
        }

        val skater = mask("skater", "hidden")
        val skaterPixels = skater.count { it }
        val jacket = mask("jacket", "hidden")
        val bind = mask("bind", "hidden")
        val reddish = { r: Int, g: Int, b: Int -> r > g + 40 && r > b + 40 }
        val jacketRed = count("jacket", jacket, reddish)
        val greenish = { r: Int, g: Int, b: Int -> g > r + 40 && g > b + 40 }
        val tattooGreen = count("tattoo", skater, greenish)
        val whiteGreen = count("white", skater, greenish)
        println("REN-32 skater $skaterPixels px; jacket IoU %.3f (red %d of %d), bind-pose control IoU %.3f; tattoo green %d, without tattoo %d"
            .format(iou(skater, jacket), jacketRed, jacket.count { it }, iou(skater, bind), tattooGreen, whiteGreen))

        assertTrue(skaterPixels > pixels / 100, "the skater is on screen and hiding its parts removes it: $skaterPixels")
        assertTrue(iou(skater, jacket) > 0.85, "the jacket takes the skater's pose: IoU ${iou(skater, jacket)}")
        assertTrue(iou(skater, jacket) > iou(skater, bind) + 0.05, "and differs from the bind pose: ${iou(skater, bind)}")
        assertTrue(jacketRed > jacket.count { it } / 2, "the jacket is red: $jacketRed")
        assertTrue(tattooGreen > skaterPixels / 20, "the tattoo shows: $tattooGreen")
        assertTrue(whiteGreen < skaterPixels / 200, "and only with the layer: $whiteGreen")
    }

    private fun savePng(name: String, rgba: ByteArray, width: Int, height: Int) {
        val image = java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_RGB)
        for (y in 0 until height) for (x in 0 until width) {
            val o = ((height - 1 - y) * width + x) * 4
            image.setRGB(x, y, ((rgba[o].toInt() and 255) shl 16) or ((rgba[o + 1].toInt() and 255) shl 8) or (rgba[o + 2].toInt() and 255))
        }
        javax.imageio.ImageIO.write(image, "png", File("build/ren32/$name.png"))
    }

    private companion object {
        const val WIDTH = 1280
        const val HEIGHT = 720
    }
}
