package com.pafoid.skate.engine.render.text

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.NonPickable
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.components.WaterMaterials
import com.pafoid.skate.engine.ecs.config.FogMode
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.renderer.passes.WorldTextPass
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.gles.GlesDevice
import com.pafoid.skate.engine.render.rhi.gles.GlesTestContext
import com.pafoid.skate.engine.render.rhi.gles.LwjglGlesApi
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.MAIN
import com.pafoid.skate.engine.render.rhi.vulkan.FrameDiff
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.VulkanDevice
import com.pafoid.skate.engine.render.rhi.vulkan.VulkanGeometryParityGpuTest
import com.pafoid.skate.engine.render.rhi.vulkan.environment
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.testing.GpuTest
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File
import kotlin.math.abs

@GpuTest
class WorldTextGpuTest {
    private class Region(val left: Int, val bottom: Int, val right: Int, val top: Int)

    private val regions = HashMap<String, Region>()
    private val picks = ArrayList<String>()
    private var draws = -1
    private var content: GameObject? = null

    @Test
    fun WorldText_OpenGl() {
        assumeTrue(glfwInit(), "no GLFW")
        check("gl", renderGl())
    }

    @Test
    fun WorldText_Gles_AsOpenGl() {
        assumeTrue(glfwInit(), "no GLFW")
        assumeTrue(GlesTestContext.available, "no OpenGL ES 3.2 context")
        val gl = renderGl()
        picks.clear()
        val gles = renderGles()
        check("gles", gles)
        assertEquals(emptyList<String>(), GlesTestContext.errors.toList())
        val shown = views.filter { it.name == OCCLUSION || it.name == FOG || it.name == floor(0f, 0) }
        val harness = BackendParityHarness(OUT, candidate = "OpenGL ES")
        val (report, failures) = harness.compare("World text", shown, gl, gles) {
            FrameDiff.Tolerance(0.5, 4, 0.99)
        }
        assertTrue(failures.isEmpty(), report)
    }

    @Test
    fun WorldText_Vulkan_AsOpenGl() {
        val errorsBefore = BackendParityHarness.assumeVulkan()
        val gl = renderGl()
        picks.clear()
        val vulkan = BackendParityHarness(VULKAN_OUT).renderAll(
            { VulkanDevice.create().also { assertTrue(it.validation, "no Vulkan validation layer") } },
            gl = false, views,
        )
        check("vulkan", vulkan)
        val compared = views.filter { it.name != PICKING && it.name != COST }
        val harness = BackendParityHarness(VULKAN_OUT)
        val (report, failures) = harness.compare("VK-24 world text parity", compared, gl, vulkan) {
            VulkanGeometryParityGpuTest.TOLERANCE
        }
        assertTrue(failures.isEmpty(), report)
        BackendParityHarness.assertNoValidationErrorsSince(errorsBefore)
    }

    private fun renderGl(): Map<String, ByteArray> =
        BackendParityHarness(OUT).renderAll({ OpenGlDevice.create() }, gl = true, views)

    private fun renderGles(): Map<String, ByteArray> {
        GlesTestContext.errors.clear()
        try {
            return BackendParityHarness(OUT, candidate = "OpenGL ES").renderAll(
                {
                    GlesTestContext.loadFunctions()
                    GlesDevice.create(LwjglGlesApi) as RhiDevice
                },
                gl = false, views, contextHints = GlesTestContext::hints,
            )
        } finally {
            GlesTestContext.unloadFunctions()
            RhiContext.device = null
        }
    }

    private val scenePasses = { pass: String -> pass in SCENE_PASSES }
    private val everyPass = { pass: String -> pass !in OVERLAYS }

    private val views: List<ParityView> = buildList {
        add(ParityView(OCCLUSION, MAIN, scenePasses) { it.occlusion(fog = false) })
        add(ParityView(FOG, MAIN, scenePasses) { it.occlusion(fog = true) })
        for (step in 0 until FLOOR_STEPS) for (drop in listOf(0f, FLOOR_DROP)) {
            add(ParityView(floor(drop, step), MAIN, scenePasses) { it.floorLabels(drop, step) })
        }
        add(ParityView(PICKING, MAIN, { it in SCENE_PASSES || it == "PickingPass" }) { it.pick() })
        add(ParityView(COST, MAIN, everyPass) { it.cost() })
        add(ParityView(SHOWN, MAIN, everyPass) { it.shown() })
        add(ParityView(EDGES, MAIN, everyPass) { it.edges() })
    }

    private fun Engine.scene(): Scene = checkNotNull(sceneManager.currentScene)

    private fun Engine.stage(eye: Vector3f, target: Vector3f) {
        val scene = scene()
        content?.takeIf { it.parent === scene }?.let(scene::removeChild)
        scene.children.filterNot { it.holds<DirectionalLightComponent>() || it.holds<CameraComponent>() }
            .forEach { it.isVisible = false }
        content = GameObject("stage").addComponent(Transform()).also(scene::addChild)
        environment()?.apply { renderFog = false; fogMode = FogMode.LINEAR; fogColor.set(0.7f, 0.75f, 0.8f) }
        look(eye, target)
    }

    private inline fun <reified T : Component> GameObject.holds(): Boolean =
        getComponent<T>() != null || children.any { it.getComponent<T>() != null }

    private fun put(name: String, at: Vector3f, component: Component, scale: Vector3f = Vector3f(1f)): GameObject {
        val transform = Transform().apply { translation.set(at); this.scale.set(scale) }
        return GameObject(name).addComponent(transform).also {
            it.attachComponent(component)
            checkNotNull(content).addChild(it)
        }
    }

    private fun Engine.box(name: String, at: Vector3f, size: Vector3f, color: Vector4f): GameObject {
        val material = Material(baseColor = color, roughnessFactor = 0.9f)
        if (color.w < 1f) material.alphaMode = AlphaMode.BLEND
        val cube = assetsManager.loadModel(EngineDefaults.Models.CUBE)
        return put(name, at, RenderComponent(cube, material), Vector3f(size).div(CUBE_SIZE))
    }

    private fun green(text: String, size: Float, facing: WorldTextFacing = WorldTextFacing.TRANSFORM) =
        WorldTextComponent(text = text, size = size, facing = facing, color = Vector4f(0f, 1f, 0f, 1f))

    private fun onFloor(text: String, size: Float) =
        WorldTextComponent(text = text, size = size, facing = WorldTextFacing.FLOOR)

    private fun Engine.region(name: String, center: Vector3f, halfX: Float, halfY: Float) {
        update(0f)
        val low = pixel(Vector3f(center).sub(halfX, halfY, 0f))
        val high = pixel(Vector3f(center).add(halfX, halfY, 0f))
        regions[name] = Region(low.first, low.second, high.first, high.second)
    }

    private fun Engine.pixel(world: Vector3f): Pair<Int, Int> {
        val camera = cameraManager.camera
        val ndc = Matrix4f(camera.projection).mul(camera.view).transformProject(Vector3f(world))
        return ((ndc.x + 1f) / 2f * WIDTH).toInt() to ((ndc.y + 1f) / 2f * HEIGHT).toInt()
    }

    private fun Engine.occlusion(fog: Boolean) {
        stage(Vector3f(0f, 0f, EYE_DISTANCE), Vector3f(0f, 0f, 0f))
        if (fog) {
            environment()?.apply { renderFog = true; fogStart = 0f; fogEnd = 16f; fogColor.set(0f, 0f, 1f) }
        }
        box("wall", Vector3f(0f, 0f, -4f), Vector3f(30f, 20f, 0.2f), Vector4f(0.05f, 0.05f, 0.05f, 1f))
        for ((i, name) in COLUMNS.withIndex()) {
            val x = -3.75f + 2.5f * i
            put(name, Vector3f(x, 0f, 0f), green("HH", 1.2f))
            val behindText = name == FRONT_OF_CUBE || name == FRONT_OF_GLASS
            val glass = name == BEHIND_GLASS || name == FRONT_OF_GLASS
            val color = if (glass) Vector4f(1f, 0f, 0f, 0.5f) else Vector4f(0.4f, 0.4f, 0.4f, 1f)
            val z = if (behindText) -1f else 1f
            box("$name box", Vector3f(x * (EYE_DISTANCE - z) / EYE_DISTANCE, 0f, z), Vector3f(1.8f, 1.8f, 0.2f), color)
        }
        for ((i, name) in COLUMNS.withIndex()) region(name, Vector3f(-3.75f + 2.5f * i, 0f, 0f), 0.7f, 0.5f)
    }

    private fun Engine.floorLabels(drop: Float, step: Int) {
        val eye = Vector3f(0.013f * step, 3f + 0.007f * step, 0.031f * step)
        stage(eye, Vector3f(0f, 0f, -9f))
        val grey = Vector4f(0.3f, 0.3f, 0.3f, 1f)
        box("floor", Vector3f(0f, -0.5f - drop, -20f), Vector3f(61.7f, 1f, 73.3f), grey)
        for (distance in listOf(5f, 10f, 15f, 20f)) {
            put("floor $distance", Vector3f(0f, 0f, -distance), green("Weapons", 0.8f, WorldTextFacing.FLOOR))
        }
    }

    private fun Engine.pick() {
        stage(Vector3f(0f, 0f, 8f), Vector3f(0f, 0f, 0f))
        val wall = box("wall", Vector3f(0f, 0f, -1f), Vector3f(30f, 20f, 0.2f), Vector4f(1f))
        val sign = put("sign", Vector3f(-2f, 1f, 0f), green("H H", 1f))
        val hidden = put("hidden", Vector3f(2f, 1f, 0f), green("H H", 1f))
        val cube = box("cube", Vector3f(2f, 1f, 1f), Vector3f(2f, 2f, 0.2f), Vector4f(1f))
        put("skipped", Vector3f(0f, -1f, 0f), green("H H", 1f)).addComponent(NonPickable())
        update(0f)
        renderer.renderResources.renderPasses.picking.renderNow(scene())
        val names = listOf(wall, sign, hidden, cube).associate { it.uId to it.name }
        for ((worldX, worldY) in listOf(-2f to 1f, -2f to 1.6f, 2f to 1f, 0f to -1f)) {
            val (x, y) = pixel(Vector3f(worldX, worldY, 0f))
            picks += names[renderer.renderResources.pickingTexture.readPixel(x, y)] ?: "nothing"
        }
    }

    private fun Engine.cost() {
        stage(Vector3f(0f, 3f, 12f), Vector3f(0f, 3f, 0f))
        box("floor", Vector3f(0f, -0.5f, 0f), Vector3f(60f, 1f, 60f), Vector4f(0.3f, 0.3f, 0.3f, 1f))
        for (i in 0 until 30) {
            put("label $i", Vector3f(-6f + 6f * (i % 3), 0.4f + 0.6f * (i / 3), 0f), green("fifteen letters", 0.5f))
        }
        val pass = renderer.renderGraph.getAllPasses().filterIsInstance<WorldTextPass>().single()
        repeat(60) { update(0f) }
        val samples = List(120) { update(0f); pass.executionTimeNs to pass.gpuTimeNs }
        draws = pass.draws
        val cpu = samples.map { it.first }.sorted()[60] / 1e6
        val gpu = samples.map { it.second }.sorted()[60] / 1e6
        println("World text, 30 labels of 15 characters: %d draw, CPU %.3f ms, GPU %.3f ms".format(draws, cpu, gpu))
    }

    private fun Engine.shown() {
        stage(Vector3f(0f, 2.6f, 8f), Vector3f(0f, 1.1f, 0f))
        box("floor", Vector3f(0f, -0.5f, 0f), Vector3f(40f, 1f, 40f), Vector4f(0.45f, 0.45f, 0.5f, 1f))
        for (i in 0 until 6) {
            val color = if (i % 2 == 0) Vector4f(0.95f, 0.9f, 0.7f, 1f) else Vector4f(0.1f, 0.15f, 0.4f, 1f)
            box("stripe $i", Vector3f(-5.1f + 0.6f * i, 2.2f, -1f), Vector3f(0.6f, 1.2f, 0.1f), color)
        }
        put("floor label", Vector3f(-1.2f, 0f, 2.6f), onFloor("Weapons", 0.8f))
        put("outlined", Vector3f(-3.6f, 2.2f, -0.9f), WorldTextComponent(text = "Outlined", size = 0.8f, outline = 1f))
        val yellow = Vector4f(1f, 0.8f, 0.2f, 1f)
        put("camera", Vector3f(3.6f, 2.4f, 0f), WorldTextComponent(
            text = "Faces the\ncamera", size = 0.5f, facing = WorldTextFacing.CAMERA, color = yellow,
        ))
        put("sign", Vector3f(0f, 1.4f, 0f), WorldTextComponent(text = "Behind glass", size = 0.6f))
        box("glass", Vector3f(0.6f, 1.4f, 0.6f), Vector3f(1.8f, 1.2f, 0.05f), Vector4f(0.2f, 0.7f, 0.9f, 0.45f))
        val water = WaterComponent(sizeX = 3f, sizeZ = 2f, depth = 0.3f, material = WaterMaterials.POOL)
        put("pool", Vector3f(3.6f, 0.35f, 1.6f), water)
        put("wet", Vector3f(3.6f, 0.2f, 1.6f), onFloor("Under", 0.7f))
        put("dry", Vector3f(3.6f, 0.8f, 2f), WorldTextComponent(text = "Over", size = 0.5f))
    }

    private fun Engine.edges() {
        stage(Vector3f(0f, 0f, 3f), Vector3f(0f, 0f, 0f))
        box("light", Vector3f(0f, 0.7f, -0.5f), Vector3f(8f, 1.4f, 0.1f), Vector4f(0.9f, 0.85f, 0.6f, 1f))
        box("dark", Vector3f(0f, -0.7f, -0.5f), Vector3f(8f, 1.4f, 0.1f), Vector4f(0.1f, 0.15f, 0.4f, 1f))
        val red = Vector4f(0.8f, 0.1f, 0.1f, 1f)
        put("plain", Vector3f(0f, 0.35f, 0f), WorldTextComponent(text = "Runway fjord", size = 0.6f, color = red))
        put("outlined", Vector3f(0f, -0.35f, 0f), WorldTextComponent(text = "Runway fjord", size = 0.6f, outline = 1f))
        put("across", Vector3f(0f, 0f, 0.1f), WorldTextComponent(text = "Mixed WAVE", size = 0.3f, outline = 1f))
    }

    private fun check(backend: String, frames: Map<String, ByteArray>) {
        val harness = BackendParityHarness(OUT)
        frames.forEach { (name, rgba) -> harness.png("$backend-$name", rgba) }

        val plain = frames.getValue(OCCLUSION)
        assertEquals(0, plain.count(BEHIND_CUBE) { g > 200 }, "$backend: text shows through a cube in front of it")
        val bare = plain.count(FRONT_OF_CUBE) { r < 10 && g > 200 && b < 10 }
        assertTrue(bare > MIN_INK, "$backend: $bare pixels of the text in front of a cube")
        val clear = plain.count(FRONT_OF_GLASS) { r < 10 && g > 200 && b < 10 }
        assertTrue(clear > MIN_INK, "$backend: $clear pixels of the text in front of glass")
        assertEquals(0, plain.count(BEHIND_GLASS) { r < 10 && g > 200 }, "$backend: text behind glass is not tinted")
        val tinted = plain.count(BEHIND_GLASS) { r > 40 && g in 60..180 }
        assertTrue(tinted > MIN_INK, "$backend: $tinted tinted pixels of the text behind glass")
        val fogged = frames.getValue(FOG).count(FRONT_OF_CUBE) { g in 90..140 && b in 100..150 }
        assertTrue(fogged > MIN_INK, "$backend: $fogged pixels of the text half in the fog")

        for (step in 0 until FLOOR_STEPS) {
            val on = frames.getValue(floor(0f, step)).ink()
            val above = frames.getValue(floor(FLOOR_DROP, step)).ink()
            println("World text $backend, floor step $step: $on pixels on the floor, $above over it")
            val steady = above > MIN_INK && abs(on - above) <= above / 50
            assertTrue(steady, "$backend step $step: $on pixels of $above on the floor")
        }
        assertEquals(listOf("sign", "wall", "cube", "wall"), picks, backend)
        assertEquals(1, draws, "$backend: 30 texts of one font")
    }

    private class Rgb(val r: Int, val g: Int, val b: Int)

    private fun ByteArray.at(x: Int, y: Int): Rgb {
        val i = (y * WIDTH + x) * 4
        return Rgb(this[i].toInt() and 255, this[i + 1].toInt() and 255, this[i + 2].toInt() and 255)
    }

    private fun ByteArray.count(region: String, matches: Rgb.() -> Boolean): Int {
        val area = regions.getValue(region)
        return (area.bottom..area.top).sumOf { y -> (area.left..area.right).count { x -> at(x, y).matches() } }
    }

    private fun ByteArray.ink(): Int =
        (0 until HEIGHT).sumOf { y -> (0 until WIDTH).count { x -> at(x, y).run { g > r + 60 && g > b + 60 } } }
}

private fun floor(drop: Float, step: Int) = "floor-${if (drop == 0f) "on" else "over"}-$step"

private val OUT = File("build/ren143")
private val VULKAN_OUT = File("build/vk24")
private val SCENE_PASSES = setOf("GeometryPass", "TransparentPass", "WorldTextPass")
private val OVERLAYS = setOf("DebugPass", "SelectionOutlinePass", "UiPass")
private const val OCCLUSION = "occlusion"
private const val FOG = "fog"
private const val PICKING = "picking"
private const val COST = "cost"
private const val SHOWN = "shown"
private const val EDGES = "edges"
private const val BEHIND_CUBE = "behind cube"
private const val FRONT_OF_CUBE = "front of cube"
private const val BEHIND_GLASS = "behind glass"
private const val FRONT_OF_GLASS = "front of glass"
private val COLUMNS = listOf(BEHIND_CUBE, FRONT_OF_CUBE, BEHIND_GLASS, FRONT_OF_GLASS)
private const val EYE_DISTANCE = 8f
private const val CUBE_SIZE = 2f
private const val WIDTH = 1280
private const val HEIGHT = 720
private const val MIN_INK = 500
private const val FLOOR_STEPS = 3
private const val FLOOR_DROP = 0.05f
