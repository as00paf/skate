package com.pafoid.skate.editor.assetimport.osm

import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.renderer.RenderTraversal
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.SHOWCASE
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.templates.showcase.FeatureShowcase
import com.pafoid.skate.testing.GpuTest
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File
import kotlin.math.abs

/**
 * The showcase city's windows are glass: a dark interior behind a transmissive pane. With the interiors lit pure green,
 * the panes let the green through (see-through) and add a reflection on top (sky, Fresnel); with the panes hidden the
 * same pixels are the bare green. Writes `build/ren124/<view>.png`: `city` is the showcase as generated,
 * `city-no-glass` the same view without the panes, `city-wide` a wider view of the street.
 */
@GpuTest
class CityGlassWindowsGpuTest {
    private val passes = { pass: String -> pass in PASSES }
    private val eye = Vector3f()
    private val target = Vector3f()

    private fun Engine.objects(material: CityMaterial): List<GameObject> {
        val out = ArrayList<GameObject>()
        RenderTraversal.forEachRendered(checkNotNull(sceneManager.currentScene)) { go ->
            if (go.name == material.id && go.getComponent<RenderComponent>() != null) out += go
        }
        return out
    }

    private fun Engine.parts(material: CityMaterial): List<RenderComponent> =
        objects(material).map { it.getComponent<RenderComponent>()!! }

    private fun RenderComponent.loaded() =
        material != null && model?.mesh?.firstOrNull()?.vertices?.isNotEmpty() == true

    /**
     * Models and materials load after the scene opens: waits until every pane and interior has both, then lets the
     * scene's opening frames (which place the camera) pass before the view is aimed.
     */
    private fun Engine.awaitWindows() {
        var frames = 0
        while (true) {
            val all = parts(CityMaterial.GLASS) + parts(CityMaterial.INTERIOR)
            if (all.isNotEmpty() && all.all { it.loaded() }) break
            check(++frames < MAX_LOAD_FRAMES) { "the city's windows did not load" }
            update(0f)
        }
        repeat(SETTLE_FRAMES) { update(0f) }
    }

    /** Faces the window nearest the City pad, from across the street, so several storeys of panes fill the frame. */
    private fun Engine.aim(distance: Float = VIEW_DISTANCE, lift: Float = 1f) {
        val pad = FeatureShowcase.AREAS.first { it.key == "city" }.center
        val p = Vector3f()
        val vertices = objects(CityMaterial.GLASS).asSequence().flatMap { go ->
            val world = go.getComponent<Transform>()!!.worldMatrix
            go.getComponent<RenderComponent>()!!.model!!.mesh.asSequence().flatMap { mesh ->
                (0 until mesh.vertices.size / 3).asSequence().map { v -> Triple(world, mesh, v) }
            }
        }
        fun position(c: Triple<Matrix4f, MeshPart, Int>, out: Vector3f): Vector3f {
            val (world, mesh, v) = c
            val xyz = mesh.vertices
            return world.transformPosition(xyz[v * 3], xyz[v * 3 + 1], xyz[v * 3 + 2], out)
        }
        val (world, mesh, v) = vertices.minBy { position(it, p).distanceSquared(pad) }
        position(Triple(world, mesh, v), target)
        val n = mesh.normals
        val normal = world.transformDirection(n[v * 3], n[v * 3 + 1], n[v * 3 + 2], Vector3f()).normalize()
        target.y = maxOf(target.y, VIEW_HEIGHT)
        eye.set(normal).mul(distance).add(target).add(0f, lift, 0f)
        look(eye, target)
    }

    private fun Engine.setup(glass: Boolean, marker: Boolean, wide: Boolean = false) {
        awaitWindows()
        if (wide) aim(WIDE_DISTANCE, WIDE_LIFT) else aim()
        for (part in parts(CityMaterial.GLASS)) {
            part.enabled = glass
            assertEquals(AlphaMode.BLEND, part.material!!.alphaMode)
            assertTrue(part.material!!.transmission > 0f, "the city's panes are glass")
        }
        for (part in parts(CityMaterial.INTERIOR)) {
            val m = part.material!!
            if (marker) {
                m.baseColor.set(0f, 0f, 0f, 1f)
                m.emissiveFactor.set(0f, MARKER_EMISSIVE, 0f)
            } else {
                val c = CityBuilder.BASE_COLORS.getValue(CityMaterial.INTERIOR)
                m.baseColor.set(c[0], c[1], c[2], c[3])
                m.emissiveFactor.set(0f)
            }
        }
    }

    @Test
    fun CityWindows_AreSeeThroughGlass_WithAReflection() {
        assumeTrue(glfwInit(), "no GLFW")
        val views = listOf(
            ParityView("city", SHOWCASE, passes) { it.setup(glass = true, marker = false) },
            ParityView("city-no-glass", SHOWCASE, passes) { it.setup(glass = false, marker = false) },
            ParityView("city-wide", SHOWCASE, passes) { it.setup(glass = true, marker = false, wide = true) },
            ParityView("marker", SHOWCASE, passes) { it.setup(glass = false, marker = true) },
            ParityView("marker-glass", SHOWCASE, passes) { it.setup(glass = true, marker = true) },
        )
        val harness = BackendParityHarness(OUT)
        val frames = harness.renderAll({ OpenGlDevice.create() }, gl = true, views)
        frames.forEach { (name, rgba) -> harness.png(name, rgba) }

        val bare = frames.getValue("marker")
        val glazed = frames.getValue("marker-glass")
        val mask = (0 until WIDTH * HEIGHT).filter { i -> green(bare, i) > MASK_GREEN }
        println("REN-124 eye $eye target $target: ${mask.size} interior pixels")
        assertTrue(mask.size > MIN_WINDOW_PIXELS, "the interiors are in view (${mask.size} green pixels)")

        val seeThrough = mask.map { green(glazed, it).toDouble() }.average()
        val bareGreen = mask.map { green(bare, it).toDouble() }.average()
        val blueGain = mask.map { (channel(glazed, it, 2) - channel(bare, it, 2)).toDouble() }.average()
        val change = mask.map { i -> (0..2).sumOf { c -> abs(channel(glazed, i, c) - channel(bare, i, c)) } }.average()
        println("REN-124 behind glass: green excess %.1f (bare %.1f), blue gain %.1f, change %.1f"
            .format(seeThrough, bareGreen, blueGain, change))
        assertTrue(seeThrough > SEE_THROUGH_GREEN, "the lit interior shows through the panes")
        assertTrue(seeThrough < bareGreen - MIN_DIMMING, "the panes do not let everything through")
        assertTrue(blueGain > MIN_BLUE_GAIN, "the panes reflect the sky")
        assertTrue(change > MIN_CHANGE, "the panes change what is behind them")
    }

    private fun channel(rgba: ByteArray, pixel: Int, c: Int) = rgba[pixel * 4 + c].toInt() and 0xFF

    /** Green above the larger of red and blue. */
    private fun green(rgba: ByteArray, pixel: Int) =
        channel(rgba, pixel, 1) - maxOf(channel(rgba, pixel, 0), channel(rgba, pixel, 2))

    private companion object {
        val OUT = File("build/ren124")
        val PASSES = setOf("ShadowPass", "GeometryPass", "TerrainPass", "WaterPass", "TransparentPass")
        const val WIDTH = 1280
        const val HEIGHT = 720
        const val MAX_LOAD_FRAMES = 600
        const val SETTLE_FRAMES = 10
        const val VIEW_DISTANCE = 14f
        const val VIEW_HEIGHT = 4f
        const val WIDE_DISTANCE = 45f
        const val WIDE_LIFT = 12f
        const val MARKER_EMISSIVE = 4f
        const val MASK_GREEN = 120
        const val MIN_WINDOW_PIXELS = 2000
        const val SEE_THROUGH_GREEN = 30.0
        const val MIN_DIMMING = 15.0
        const val MIN_BLUE_GAIN = 4.0
        const val MIN_CHANGE = 12.0
    }
}
