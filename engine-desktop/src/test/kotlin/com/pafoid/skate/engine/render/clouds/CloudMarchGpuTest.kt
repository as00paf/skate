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
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.DayNightCycleComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.capture.CaptureCamera
import com.pafoid.skate.engine.render.capture.CaptureView
import com.pafoid.skate.engine.render.marks.HEIGHT
import com.pafoid.skate.engine.render.marks.MarksGpuStage
import com.pafoid.skate.engine.render.marks.WIDTH
import com.pafoid.skate.engine.render.marks.scene
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.vulkan.FrameDiff
import com.pafoid.skate.engine.render.rhi.vulkan.RhiBackend
import com.pafoid.skate.engine.render.rhi.vulkan.VulkanDevice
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
    private val gpu = MarksGpuStage(File("build/ren138"))
    private val viewProjection = Matrix4f()
    private val eye = Vector3f(0f, 1.7f, 0f)

    @AfterEach
    fun restore() {
        PostProcessConfig.shared.quality = quality
        RhiContext.device = null
    }

    private fun Engine.stage(clouds: CloudLayerComponent?, hour: Float, vararg walls: Pair<Vector3f, Vector3f>) {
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
        sceneManager.openScene(scene, forceSingle = true)
    }

    private fun Engine.look(target: Vector3f) {
        cameraManager.transform.translation.set(eye)
        cameraManager.transform.lookAt(target)
    }

    private fun Engine.settle(expected: CloudTier) {
        val pass = renderer.renderResources.renderPasses.clouds
        repeat(SETTLE_FRAMES) {
            update(0f)
            if (pass.drew) {
                assertEquals(expected, pass.tier)
                Thread.sleep(FADE_MS)
                repeat(STILL_FRAMES) { update(0f) }
                return
            }
            Thread.sleep(SETTLE_SLEEP_MS)
        }
        error("no clouds (tier ${pass.tier})")
    }

    private class Gaze(val target: Vector3f, val hour: Float = NOON)

    private fun view(
        name: String, gaze: Gaze, clouds: CloudLayerComponent?,
        graphics: PostProcessQuality = PostProcessQuality.HIGH, vararg walls: Pair<Vector3f, Vector3f>,
    ) = MarksGpuStage.View(name, { it in PASSES }) {
        PostProcessConfig.shared.quality = graphics
        stage(clouds, gaze.hour, *walls)
        look(gaze.target)
        if (clouds != null) settle(CloudTier.VOLUMETRIC)
        val camera = cameraManager.camera
        camera.projection.mul(camera.view, viewProjection)
    }

    @Test
    fun Look_AtNoonAndAtALowSun() {
        assumeTrue(glfwInit(), "no GLFW")
        val clouds = { CloudLayerComponent(seed = SEED) }
        val views = listOf(
            view("noon-sky-only", Gaze(NORTH), null),
            view("noon-high", Gaze(NORTH), clouds()),
            view("noon-medium", Gaze(NORTH), clouds(), graphics = PostProcessQuality.MEDIUM),
            view("noon-ultra", Gaze(NORTH), clouds(), graphics = PostProcessQuality.ULTRA),
            view("low-towards", Gaze(LOW_SUN, LOW), clouds()),
            view("low-away", Gaze(Vector3f(LOW_SUN).mul(-1f, 1f, -1f), LOW), clouds()),
        )
        val frames = gpu.render(views, vulkan = false)
        gpu.save("gl", frames)

        val sky = frames.getValue("noon-sky-only")
        for (name in listOf("noon-high", "noon-medium", "noon-ultra")) {
            val lit = frames.getValue(name)
            val covered = upperSky().count { brightness(lit, it) > brightness(sky, it) + 15 }
            val clear = upperSky().count { abs(brightness(lit, it) - brightness(sky, it)) <= 2 }
            assertTrue(covered > upperSky().count() / 10, "$name: $covered cloud pixels")
            assertTrue(clear > upperSky().count() / 10, "$name: $clear clear pixels")
        }
        val levels = listOf("noon-high", "noon-medium", "noon-ultra").map { name ->
            upperSky().map { brightness(frames.getValue(name), it) }.average()
        }
        assertTrue(levels.max() - levels.min() < 4, "every quality is equally bright: $levels")
    }

    @Test
    fun Walls_HideCloudsBehindThem_AndSinkIntoCloudsAroundThem() {
        assumeTrue(glfwInit(), "no GLFW")
        val near = Vector3f(25f, 15f, -40f) to Vector3f(8f, 15f, 1f)
        val tower = Vector3f(0f, 300f, -800f) to Vector3f(100f, 300f, 1f)
        val low = CloudLayerComponent(seed = SEED, coverage = 1f, density = 2f, cloudType = 1f)
            .apply { altitude = 100f; thickness = 400f }
        val target = Gaze(Vector3f(0f, 201.7f, -800f))
        val views = listOf(
            view("walls-off", target, null, walls = arrayOf(near, tower)),
            view("walls-on", target, low, walls = arrayOf(near, tower)),
        )
        val frames = gpu.render(views, vulkan = false)
        gpu.save("gl", frames)
        fun change(x: Float, y: Float, z: Float): Int {
            val i = pixel(x, y, z)
            val (off, on) = listOf("walls-off", "walls-on").map(frames::getValue)
            return (0..2).maxOf { abs(byte(on, i + it) - byte(off, i + it)) }
        }
        assertTrue(change(25f, 20f, -39f) <= 1, "a wall in front of every cloud keeps its colour")
        assertTrue(change(0f, 40f, -799f) <= 1, "the tower's foot stands below the layer")
        assertTrue(change(0f, 330f, -799f) > 20, "the tower's top is in the clouds: ${change(0f, 330f, -799f)}")
    }

    /** The frame at the end of [act], with no still frame after it, and the same view drawn from scratch. */
    private fun Engine.compare(act: Engine.() -> Unit): Pair<ByteArray, ByteArray> {
        look(NORTH)
        repeat(STILL_FRAMES) { update(0f) }
        act()
        val march = renderer.renderResources.renderPasses.cloudMarch
        val live = renderer.readFrame().rgba
        march.settled = true
        update(0f)
        march.settled = false
        return live to renderer.readFrame().rgba
    }

    private fun Engine.turn() {
        for (i in 0..30) {
            look(Vector3f(NORTH).rotateY(0.6f * (1f - i / 30f)))
            update(0f)
        }
    }

    private fun Engine.drift() {
        val clock = checkNotNull(scene().getComponent<EnvironmentComponent>()).runtime
        for (i in 0..60) {
            clock.replayTime = i / 60f
            update(0f)
        }
    }

    private fun Engine.moveWall() {
        val wall = checkNotNull(scene().children.first { it.name == "Wall" }.getComponent<Transform>())
        for (i in 0..30) {
            wall.translation.x = -30f + i
            update(0f)
        }
    }

    private fun Engine.alternateCameras() {
        val mine = cameraManager.camera
        val other = CameraComponent()
        repeat(12) {
            for ((camera, target) in listOf(other to LOW_SUN, mine to NORTH)) {
                cameraManager.camera = camera
                look(target)
                update(0f)
            }
        }
    }

    private fun Engine.cut() {
        look(LOW_SUN)
        repeat(5) { update(0f) }
        look(NORTH)
        update(0f)
    }

    @Test
    fun History_FollowsTheView_WithoutGhosts() {
        assumeTrue(glfwInit(), "no GLFW")
        val acts = listOf<Triple<String, Double, Engine.() -> Unit>>(
            Triple("a turning camera", 2.5) { turn() },
            Triple("drifting clouds", 1.0) { drift() },
            Triple("a passing wall", 0.4) { moveWall() },
            Triple("two cameras", 0.4) { alternateCameras() },
            Triple("a cut", 1.2) { cut() },
        )
        val gaps = HashMap<String, Double>()
        val clouds = CloudLayerComponent(seed = SEED, windSpeedMultiplier = FAST_WIND)
        val wall = Vector3f(-30f, 10f, -40f) to Vector3f(4f, 12f, 1f)
        val stage = view("moving", Gaze(NORTH), clouds, PostProcessQuality.MEDIUM, wall)
        val moving = MarksGpuStage.View("moving", stage.passes) {
            stage.setup(this)
            for ((name, _, act) in acts) {
                val (live, exact) = compare(act)
                gaps[name] = (0 until HEIGHT / 2 * WIDTH).map { it * 4 }
                    .map { abs(brightness(live, it) - brightness(exact, it)) }.average()
            }
        }
        gpu.render(listOf(moving), vulkan = false)
        for ((name, limit) in acts) {
            assertTrue(gaps.getValue(name) < limit, "$name: ${gaps.getValue(name)} from the view drawn from scratch")
        }
    }

    @Test
    fun FirstCapture_OfAFreshScene_LooksLikeALaterOne() {
        assumeTrue(glfwInit(), "no GLFW")
        for (quality in listOf(CloudQuality.VOLUMETRIC, CloudQuality.FLAT)) {
            lateinit var first: ByteArray
            lateinit var later: ByteArray
            val fresh = MarksGpuStage.View("capture-$quality", { it in PASSES }) {
                PostProcessConfig.shared.quality = PostProcessQuality.HIGH
                stage(CloudLayerComponent(quality = quality, seed = SEED), NOON)
                renderer.capture = CaptureView(CaptureCamera.Free.lookingAt(eye, NORTH))
                update(0f)
                first = renderer.readFrame().rgba
                settle(CloudTier.valueOf(quality.name))
                later = renderer.readFrame().rgba
            }
            gpu.save("gl", gpu.render(listOf(fresh), vulkan = false))
            val different = first.indices.count { abs(byte(first, it) - byte(later, it)) > 1 }
            assertEquals(0, different, "$quality: bytes that differ between the first capture and a later one")
        }
    }

    private fun parityViews(): List<MarksGpuStage.View> {
        fun settled(view: MarksGpuStage.View) = MarksGpuStage.View(view.name, view.passes) {
            renderer.renderResources.renderPasses.cloudMarch.settled = false
            view.setup(this)
            renderer.renderResources.renderPasses.cloudMarch.settled = true
        }
        val clouds = { CloudLayerComponent(seed = SEED) }
        val tower = Vector3f(0f, 300f, -800f) to Vector3f(100f, 300f, 1f)
        val low = CloudLayerComponent(seed = SEED, coverage = 1f, density = 2f, cloudType = 1f)
            .apply { altitude = 100f; thickness = 400f }
        val patchy = CloudLayerComponent(seed = SEED, coverage = 0.4f, shapeScale = 2f, shadowStrength = 1f)
        val walls = view("parity-tower", Gaze(Vector3f(0f, 201.7f, -800f)), low, walls = arrayOf(tower))
        val shaded = view("parity-shadow", Gaze(NORTH), patchy)
        val turning = view("parity-turning", Gaze(NORTH), clouds(), PostProcessQuality.MEDIUM)
        return listOf(
            settled(view("parity-noon", Gaze(NORTH), clouds())),
            settled(view("parity-low-sun", Gaze(LOW_SUN, LOW), clouds())),
            settled(walls),
            settled(MarksGpuStage.View(shaded.name, { it in PASSES + "CloudShadowPass" }, shaded.setup)),
            MarksGpuStage.View(turning.name, turning.passes) {
                settled(turning).setup(this)
                update(0f)
                renderer.renderResources.renderPasses.cloudMarch.settled = false
                turn()
            },
        )
    }

    @Test
    fun Vulkan_DrawsTheVolumetricCloudsAsOpenGlDoes() {
        assumeTrue(RhiBackend.selected() == RhiBackend.VULKAN, "Vulkan is opt-in: set SKATE_RHI=vulkan")
        assumeTrue(glfwInit(), "no GLFW")
        assumeTrue(runCatching { VulkanDevice.create().close() }.isSuccess, "no Vulkan driver")
        val before = VulkanDevice.validationErrors
        val expected = gpu.render(parityViews(), vulkan = false)
        var validated = false
        val views = parityViews().map { view ->
            MarksGpuStage.View(view.name, view.passes) {
                validated = (RhiContext.require() as VulkanDevice).validation
                view.setup(this)
            }
        }
        val actual = gpu.render(views, vulkan = true)
        gpu.save("gl", expected)
        gpu.save("vulkan", actual)
        val diffs = expected.mapValues { (name, frame) -> FrameDiff(frame, actual.getValue(name)) }
        for ((name, diff) in diffs) println("$name: ${diff.summary()}")
        val failed = diffs.filterValues { !it.meets(PARITY) }.keys
        assertTrue(failed.isEmpty(), "Vulkan differs from OpenGL in $failed")
        assertTrue(validated, "the validation layer is active")
        assertEquals(before, VulkanDevice.validationErrors, "Vulkan validation errors (see the skate.rhi.vulkan log)")
    }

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
        val PARITY = FrameDiff.Tolerance(maxMean = 0.25, channel = 2, minShareWithin = 0.999)
        const val FLOOR = 60
        const val NOON = 12f
        const val LOW = 17.3f
        const val SEED = 4242
        const val SETTLE_FRAMES = 1200
        const val SETTLE_SLEEP_MS = 25L
        const val STILL_FRAMES = 40
        const val FAST_WIND = 30f
        const val FADE_MS = 1_100L
    }
}
