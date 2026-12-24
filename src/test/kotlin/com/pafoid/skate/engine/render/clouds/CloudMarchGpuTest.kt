package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneCamera
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.DayNightCycleComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.MAIN
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.VulkanDevice
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.testing.GpuTest
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File
import kotlin.math.abs

@GpuTest
class CloudMarchGpuTest {
    private val quality = PostProcessConfig.shared.quality
    private val out = File("build/ren137")
    private val viewProjection = Matrix4f()
    private val eye = Vector3f(0f, 1.7f, 0f)

    @AfterEach
    fun restore() {
        PostProcessConfig.shared.quality = quality
        RhiContext.device = null
    }

    private fun Engine.stage(clouds: CloudLayerComponent?, hour: Float, vararg walls: Pair<Vector3f, Vector3f>): Scene {
        val scene = Scene("Clouds")
        val sky = Texture(filePath = EngineDefaults.Textures.SKY_HDRI)
        scene.addComponent(EnvironmentComponent(skyTexture = sky, animateInEditor = false))
        SceneCamera.addDefault(SceneSun.addDefaults(scene))
        checkNotNull(scene.getComponent<DayNightCycleComponent>()).timeOfDay = hour
        scene.addChild(prefabsGenerator.spawnFloor(FLOOR))
        val material = Material(baseColor = Vector4f(0.6f, 0.15f, 0.1f, 1f), roughnessFactor = 1f)
        for ((at, halfSize) in walls) {
            val cube = assetsManager.loadModel(EngineDefaults.Models.CUBE)
            val transform = Transform(at).apply { scale.set(halfSize) }
            scene.addChild(GameObject("Wall").addComponent(transform).addComponent(RenderComponent(cube, material)))
        }
        clouds?.let { scene.addComponent(it) }
        sceneManager.openScene(scene)
        if (sceneManager.currentScene !== scene) sceneManager.switchScene(scene)
        return scene
    }

    private fun Engine.settle(expected: CloudTier) {
        val pass = renderer.renderResources.renderPasses.clouds
        val started = System.nanoTime()
        repeat(SETTLE_FRAMES) {
            update(0f)
            if (pass.drew) {
                assertEquals(expected, pass.tier)
                Thread.sleep(FADE_MS)
                println("REN-137 ${pass.tier} clouds drawn after ${(System.nanoTime() - started) / 1_000_000} ms")
                return
            }
            Thread.sleep(SETTLE_SLEEP_MS)
        }
        error("no clouds (tier ${pass.tier})")
    }

    private fun view(
        name: String, target: Vector3f, clouds: CloudLayerComponent?, hour: Float = NOON,
        graphics: PostProcessQuality = PostProcessQuality.HIGH, vararg walls: Pair<Vector3f, Vector3f>,
    ) = ParityView(name, MAIN, { it in PASSES }) { e ->
        PostProcessConfig.shared.quality = graphics
        e.stage(clouds, hour, *walls)
        e.look(eye, target)
        if (clouds != null) e.settle(CloudTier.VOLUMETRIC)
        val camera = e.cameraManager.camera
        camera.projection.mul(camera.view, viewProjection)
    }

    @Test
    fun Look_AtNoonAndAtALowSun() {
        assumeTrue(glfwInit(), "no GLFW")
        val clouds = { CloudLayerComponent(seed = SEED) }
        val views = listOf(
            view("noon-sky-only", NORTH, null),
            view("noon-high", NORTH, clouds()),
            view("noon-medium", NORTH, clouds(), graphics = PostProcessQuality.MEDIUM),
            view("noon-ultra", NORTH, clouds(), graphics = PostProcessQuality.ULTRA),
            view("noon-overcast", NORTH, CloudLayerComponent(seed = SEED, coverage = 0.85f)),
            view("noon-up", Vector3f(0f, 12f, -10f), clouds()),
            view("low-towards", LOW_SUN, clouds(), LOW),
            view("low-away", Vector3f(LOW_SUN).mul(-1f, 1f, -1f), clouds(), LOW),
        )
        val frames = harness().renderAll({ OpenGlDevice.create() }, gl = true, views)
        frames.forEach { (name, pixels) -> harness().png(name, pixels) }

        val sky = frames.getValue("noon-sky-only")
        for (name in listOf("noon-high", "noon-medium", "noon-ultra")) {
            val lit = frames.getValue(name)
            val covered = upperSky().count { brightness(lit, it) > brightness(sky, it) + 15 }
            val clear = upperSky().count { abs(brightness(lit, it) - brightness(sky, it)) <= 2 }
            println("REN-137 $name: ${100 * covered / upperSky().count()}% clouds, ${100 * clear / upperSky().count()}% clear")
            assertTrue(covered > upperSky().count() / 10, "$name: $covered cloud pixels")
            assertTrue(clear > upperSky().count() / 10, "$name: $clear clear pixels")
        }
    }

    @Test
    fun Walls_HideCloudsBehindThem_AndSinkIntoCloudsAroundThem() {
        assumeTrue(glfwInit(), "no GLFW")
        val near = Vector3f(25f, 15f, -40f) to Vector3f(8f, 15f, 1f)
        val tower = Vector3f(0f, 300f, -800f) to Vector3f(100f, 300f, 1f)
        val low = CloudLayerComponent(seed = SEED, coverage = 1f, density = 2f, cloudType = 1f, altitude = 100f, thickness = 400f)
        val target = Vector3f(0f, 201.7f, -800f)
        val views = listOf(
            view("walls-off", target, null, walls = arrayOf(near, tower)),
            view("walls-on", target, low, walls = arrayOf(near, tower)),
        )
        val frames = harness().renderAll({ OpenGlDevice.create() }, gl = true, views)
        frames.forEach { (name, pixels) -> harness().png(name, pixels) }
        fun change(x: Float, y: Float, z: Float): Int {
            val i = pixel(x, y, z)
            return (0..2).maxOf { abs(byte(frames.getValue("walls-on"), i + it) - byte(frames.getValue("walls-off"), i + it)) }
        }
        assertTrue(change(25f, 20f, -39f) <= 1, "a wall in front of every cloud keeps its colour")
        assertTrue(change(0f, 40f, -799f) <= 1, "the tower's foot stands below the layer")
        assertTrue(change(0f, 330f, -799f) > 20, "the tower's top is in the clouds: ${change(0f, 330f, -799f)}")
    }

    @Test
    fun Vulkan_WithoutTheMarch_KeepsTheFlatLayer() {
        val before = BackendParityHarness.assumeVulkan()
        val views = listOf(
            ParityView("vulkan-fallback", MAIN, { it in PASSES }) { e ->
                PostProcessConfig.shared.quality = PostProcessQuality.HIGH
                e.stage(CloudLayerComponent(quality = CloudQuality.VOLUMETRIC, seed = SEED), NOON)
                e.look(eye, NORTH)
                e.settle(CloudTier.FLAT)
            },
        )
        val frames = harness().renderAll({ VulkanDevice.create() }, gl = false, views)
        harness().png("vulkan-fallback", frames.getValue("vulkan-fallback"))
        BackendParityHarness.assertNoValidationErrorsSince(before)
    }

    @Test
    fun Cost_At1080p_PerQuality() {
        assumeTrue(glfwInit(), "no GLFW")
        val views = listOf(
            view("cost", NORTH, CloudLayerComponent(seed = SEED)).let { base ->
                ParityView(base.name, base.scene, base.passes) { e ->
                    base.setup(e)
                    e.resizeFrameBuffer(1920, 1080)
                    e.measure("horizon", NORTH)
                    e.measure("sky", Vector3f(0f, 12f, -10f))
                    e.resizeFrameBuffer(WIDTH, HEIGHT)
                }
            },
        )
        harness().renderAll({ OpenGlDevice.create() }, gl = true, views)
    }

    private fun Engine.measure(name: String, target: Vector3f) {
        look(eye, target)
        val passes = renderer.renderResources.renderPasses
        val march = PostProcessQuality.entries.associateWith { ArrayList<Long>() }
        val composite = PostProcessQuality.entries.associateWith { ArrayList<Long>() }
        val component = checkNotNull(sceneManager.currentScene?.getComponent<CloudLayerComponent>())
        for (coverage in listOf(component.coverage, 1f)) {
            component.coverage = coverage
            march.values.forEach { it.clear() }
            composite.values.forEach { it.clear() }
            repeat(BATCHES) { batch ->
                for (graphics in PostProcessQuality.entries) {
                    PostProcessConfig.shared.quality = graphics
                    repeat(FRAMES) {
                        update(0f)
                        if (batch > 0 && it >= FRAMES / 4) {
                            march.getValue(graphics) += passes.cloudMarch.gpuTimeNs
                            composite.getValue(graphics) += passes.clouds.gpuTimeNs
                        }
                    }
                }
            }
            for (graphics in PostProcessQuality.entries) {
                println("REN-137 1920x1080 $name coverage $coverage $graphics: march %.3f ms, composite %.3f ms".format(
                    median(march.getValue(graphics)), median(composite.getValue(graphics)),
                ))
            }
        }
        component.coverage = CloudLayerComponent().coverage
    }

    private fun median(times: List<Long>): Double = times.sorted()[times.size / 2] / 1e6

    private fun harness() = BackendParityHarness(out, WIDTH, HEIGHT)

    private fun upperSky() = (HEIGHT / 2 * WIDTH until HEIGHT * WIDTH).asSequence().map { it * 4 }

    private fun pixel(x: Float, y: Float, z: Float): Int {
        val p = viewProjection.transform(Vector4f(x, y, z, 1f))
        val px = ((p.x / p.w * 0.5f + 0.5f) * WIDTH).toInt()
        val py = ((p.y / p.w * 0.5f + 0.5f) * HEIGHT).toInt()
        check(px in 0 until WIDTH && py in 0 until HEIGHT) { "($x, $y, $z) is off screen" }
        return (py * WIDTH + px) * 4
    }

    private fun byte(rgba: ByteArray, i: Int) = rgba[i].toInt() and 0xFF

    private fun brightness(rgba: ByteArray, i: Int) = (byte(rgba, i) + byte(rgba, i + 1) + byte(rgba, i + 2)) / 3

    private companion object {
        val PASSES = setOf("ShadowPass", "GeometryPass", "TerrainPass", "CloudMarchPass", "CloudCompositePass")
        val NORTH = Vector3f(0f, 7f, -20f)
        val LOW_SUN = Vector3f(-12.4f, 5f, 15.4f)
        const val WIDTH = 1280
        const val HEIGHT = 720
        const val FLOOR = 60
        const val NOON = 12f
        const val LOW = 17.3f
        const val SEED = 4242
        const val SETTLE_FRAMES = 1200
        const val SETTLE_SLEEP_MS = 25L
        const val FADE_MS = 1_100L
        const val BATCHES = 5
        const val FRAMES = 40
    }
}
