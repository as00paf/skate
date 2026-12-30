package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneCamera
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.DayNightCycleComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TrailWriterComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.TrailStampSystem
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.render.renderer.passes.GeometryPass
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.gles.GlesDevice
import com.pafoid.skate.engine.render.rhi.gles.GlesTestContext
import com.pafoid.skate.engine.render.rhi.gles.GlslToGles
import com.pafoid.skate.engine.render.rhi.gles.LwjglGlesApi
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.VulkanDevice
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.engine.render.terrain.deform.DeformationField
import com.pafoid.skate.engine.render.terrain.deform.MeshTrailSettings
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.engine.terrain.surface.TrailStampKind
import com.pafoid.skate.testing.GpuTest
import com.pafoid.skate.testing.orFail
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
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

@GpuTest
class MeshTrailsGpuTest {
    @AfterEach
    fun tearDown() {
        MeshTrailSettings.windowTexels = DeformationField.DEFAULT_SIZE
        GlesTestContext.unloadFunctions()
        RhiContext.device = null
    }

    private val points = HashMap<String, Pair<Int, Int>>()
    private val sleds = ArrayList<GameObject>()

    private fun Engine.slab(name: String, x: Float, z: Float, half: Vector3f, asks: Boolean): GameObject {
        val snow = Material(baseColor = Vector4f(0.9f, 0.92f, 0.95f, 1f), roughnessFactor = 0.8f, surface = "snow")
        val at = Vector3f(x, height(z), z).fma(-half.y, NORMAL)
        val transform = Transform(at).apply {
            scale.set(half)
            rotation.x = SLOPE_DEGREES
        }
        val cube = assetsManager.loadModel(EngineDefaults.Models.CUBE)
        return GameObject(name).addComponent(transform)
            .addComponent(RenderComponent(cube, snow, receiveTrails = asks))
            .addComponent(RigidBody3D(0f, BodyType.Static))
            .addComponent(BoxCollider3D(Vector3f(1f)))
    }

    private fun Engine.sled(color: Vector4f): GameObject {
        val cube = assetsManager.loadModel(EngineDefaults.Models.CUBE)
        val place = Transform(Vector3f(0f, 0.3f, 0f)).apply { scale.set(0.55f, 0.15f, 0.8f) }
        val body = GameObject("Body").addComponent(place)
            .addComponent(RenderComponent(cube, Material(baseColor = color)))
        return GameObject("Sled").addComponent(Transform().apply { rotation.x = SLOPE_DEGREES })
            .addComponent(
                TrailWriterComponent(wheels = true, wheelHalfTrack = 0.5f, wheelHalfBase = 0f, wheelRadius = 0.13f),
            ).also { it.addChild(body) }
    }

    private fun Engine.open(scene: Scene) {
        scene.addComponent(
            EnvironmentComponent(renderFog = false, skyTexture = Texture(filePath = EngineDefaults.Textures.SKY_HDRI)),
        )
        scene.addComponent(DayNightCycleComponent(timeOfDay = HOUR))
        SceneCamera.addDefault(SceneSun.addDefaults(scene))
        sceneManager.openScene(scene, forceSingle = true)
    }

    private fun Engine.scene() = sceneManager.currentScene.orFail()

    private fun Engine.stage() {
        val scene = Scene("Run")
        for (z in listOf(-6f, 6f)) scene.addChild(slab("Floor", 0f, z, Vector3f(5f, 0.25f, 6f / COS), asks = true))
        scene.addChild(slab("Beside", 8.5f, 0f, Vector3f(3f, 0.25f, 12f / COS), asks = false))
        scene.addChild(
            GameObject("Valley").addComponent(Transform(Vector3f(0f, -8f, 0f))).addComponent(
                TerrainComponent(sizeMetres = 64f, chunkQuads = 16, recipe = TerrainPreset.FLAT.recipe()).apply {
                    layers.replaceAll { it.copy(surface = "snow") }
                },
            ),
        )
        sleds.clear()
        sleds += listOf(sled(Vector4f(0.8f, 0.15f, 0.1f, 1f)), sled(Vector4f(0.1f, 0.3f, 0.8f, 1f)))
        sleds.forEach(scene::addChild)
        place(START)
        open(scene)
        look(Vector3f(-3f, height(14f) + 6f, 14f), Vector3f(1.5f, height(0f), 0f))
        repeat(60) { update(1f / 60f) }
    }

    private fun place(z: Float) = sleds.forEachIndexed { i, sled ->
        sled.requireComponent<Transform>().translation.set(trackX(i, z), height(z) + 0.02f, z)
    }

    private fun trackX(sled: Int, z: Float) = (if (sled == 0) -2.4f else 1.8f) + sin(z * 0.35f + sled)

    private fun Engine.ride() {
        runtimePlaying = true
        scene().isRunning = true
        var z = START
        while (z < END) {
            place(z)
            update(1f / 60f)
            z += SPEED / 60f
        }
        runtimePlaying = false
        scene().isRunning = false
        scene().requireComponent<DayNightCycleComponent>().timeOfDay = HOUR
        val store = scene().meshTrails.store
        assertTrue(store.depthAt(trackX(0, 0f) - 0.5f, 0f) > 0.05f, "the sleds pressed their runners")
        val sink = scene().meshTrails.sinkOn(SurfaceTypes.SNOW).orFail()
        sink.stamp(4f, PROBE_Z, 25f, PROBE_Z, 0.5f, 1f, TrailStampKind.BODY)
        point(ON_UPPER, trackX(0, -3f) - 0.5f, -3f)
        point(ON_LOWER, trackX(1, 4f) + 0.5f, 4f)
        point(ON_PROBE, 4.6f, PROBE_Z)
        point(BESIDE, 8f, PROBE_Z)
        val valley = scene().findFirstByName("Valley").orFail().requireComponent<Transform>().translation.y
        point(VALLEY, 20f, PROBE_Z, valley)
    }

    private fun Engine.point(name: String, x: Float, z: Float, y: Float = height(z)) {
        update(0f)
        val camera = cameraManager.camera
        val ndc = Matrix4f(camera.projection).mul(camera.view).transformProject(Vector3f(x, y, z))
        points[name] = ((ndc.x + 1f) / 2f * WIDTH).toInt() to ((ndc.y + 1f) / 2f * HEIGHT).toInt()
    }

    private fun view(name: String, setup: Engine.() -> Unit) =
        ParityView(name, BackendParityHarness.MAIN, { it in PASSES }) {
            it.setup()
        }

    private val views = listOf(
        view(BARE) { stage() },
        view(RIDDEN) {
            ride()
            place(END)
        },
        view(SMALL) {
            MeshTrailSettings.windowTexels = 1024
            update(0f)
        },
        view(RESET) {
            MeshTrailSettings.windowTexels = DeformationField.DEFAULT_SIZE
            scene().meshTrails.store.clear()
            place(START)
        },
    )

    @Test
    fun TwoBodies_LeaveTrailsOnTheMeshThatAsksOnly_OnGlesAsOnOpenGl() {
        assumeTrue(GlesTestContext.available, "no OpenGL ES 3.2 context")
        for (es30 in listOf(false, true)) {
            GlesTestContext.errors.clear()
            GlesTestContext.unloadFunctions()
            val name = if (es30) "OpenGL ES 3.0" else "OpenGL ES"
            val harness = BackendParityHarness(File("build/ren158/$name"), WIDTH, HEIGHT, candidate = name)
            val limits = if (es30) GlslToGles.ES30_LIMITS else emptyMap()
            val openGl = { OpenGlDevice.create(shaderLimits = limits, allowBlockCompression = false) }
            val gl = harness.renderAll(openGl, gl = true, views)
            assertTrails("OpenGL", gl)
            val create = {
                GlesTestContext.loadFunctions()
                GlesDevice.create(LwjglGlesApi, forceEs30 = es30)
            }
            val gles = harness.renderAll(create, gl = false, views, contextHints = GlesTestContext::hints)
            val (report, failures) = harness.compare("Trails on meshes", views, gl, gles) {
                BackendParityHarness.TOLERANCE
            }
            assertTrails(name, gles)
            assertTrue(failures.isEmpty(), report)
            assertEquals(emptyList<String>(), GlesTestContext.errors.toList())
        }
    }

    @Test
    fun TwoBodies_LeaveTheSameTrailsOnVulkanAsOnOpenGl() {
        val errorsBefore = BackendParityHarness.assumeVulkan()
        val harness = BackendParityHarness(File("build/vk29"), WIDTH, HEIGHT)
        val gl = harness.renderAll({ OpenGlDevice.create() }, gl = true, views)
        assertTrails("OpenGL", gl)
        val vulkan = harness.renderAll(::validatedVulkan, gl = false, views)
        val (report, failures) = harness.compare("Trails on meshes", views, gl, vulkan) {
            BackendParityHarness.TOLERANCE
        }
        assertTrails("Vulkan", vulkan)
        assertTrue(failures.isEmpty(), report)
        BackendParityHarness.assertNoValidationErrorsSince(errorsBefore)
    }

    private fun validatedVulkan() =
        VulkanDevice.create().also { assertTrue(it.validation, "no Vulkan validation layer") }

    private fun assertTrails(backend: String, frames: Map<String, ByteArray>) {
        fun green(view: String, point: String): Int {
            val (x, y) = points.getValue(point)
            return frames.getValue(view)[(y * WIDTH + x) * 4 + 1].toInt() and 255
        }
        val greens = points.keys.associateWith { p -> listOf(BARE, RIDDEN, SMALL).map { green(it, p) } }
        println("Trails on meshes, $backend: $greens")
        for (view in listOf(RIDDEN, SMALL)) {
            for (point in listOf(ON_UPPER, ON_LOWER, ON_PROBE)) {
                assertTrue(green(view, point) < green(BARE, point) - 10, "$backend, $view: $point is not darker")
            }
            for (point in listOf(BESIDE, VALLEY)) {
                assertEquals(green(BARE, point), green(view, point), "$backend, $view: $point")
            }
        }
        val cleared = frames.getValue(BARE).contentEquals(frames.getValue(RESET))
        assertTrue(cleared, "$backend: without trails a mesh that asks looks as before")
    }

    private val cost = ParityView("cost", BackendParityHarness.MAIN, { it in PASSES }) { it.measure() }

    private fun Engine.crowd(): GameObject {
        val scene = Scene("Run")
        val run = slab("Floor", 0f, 0f, Vector3f(40f, 0.25f, 120f), asks = true)
        scene.addChild(run)
        sleds.clear()
        repeat(6) { sleds += sled(Vector4f(0.8f, 0.15f, 0.1f, 1f)) }
        sleds.forEach(scene::addChild)
        open(scene)
        return run
    }

    private fun Engine.moveCrowd(frame: Int) {
        val z = -30f + frame * 25f / 60f
        sleds.forEachIndexed { i, sled ->
            val x = -6f + 2.4f * i + sin(z * 0.2f)
            sled.requireComponent<Transform>().translation.set(x, height(z) + 0.02f, z)
        }
        look(Vector3f(0f, height(z + 8f) + 4f, z + 8f), Vector3f(0f, height(z), z))
    }

    private fun Engine.measure() {
        val run = crowd()
        val scene = scene()
        resizeFrameBuffer(1920, 1080)
        val stamping = systemManager.getSystem<TrailStampSystem>().orFail().apply { enabled = false }
        val geometry = renderer.renderGraph.getAllPasses().filterIsInstance<GeometryPass>().single()
        val mesh = run.requireComponent<RenderComponent>()
        val times = List(2) { List(3) { ArrayList<Long>() } }
        repeat(24) { batch ->
            for (on in 0..1) {
                mesh.receiveTrails = on == 1
                scene.meshTrails.store.clear()
                repeat(120) { frame ->
                    moveCrowd(frame)
                    update(0f)
                    val begun = System.nanoTime()
                    if (on == 1) stamping.fixedUpdate(1f / 60f)
                    val stamped = System.nanoTime() - begun
                    if (batch > 3 && frame > 59) {
                        times[on][0] += geometry.gpuTimeNs
                        times[on][1] += geometry.executionTimeNs
                        times[on][2] += stamped
                    }
                }
            }
        }
        assertTrue(scene.meshTrails.store.tileCount > 40, "six sleds pressed ${scene.meshTrails.store.tileCount} tiles")
        val (off, on) = times.map { mode -> mode.map { it.sorted()[it.size / 2] / 1e6 } }
        gpuMs = on[0] - off[0]
        cpuMs = on[1] - off[1] + on[2]
        println(
            ("Trails on meshes at 1920x1080, six sleds at 25 m/s: GPU %.3f ms off, %.3f on; " +
                "CPU of the pass %.3f off, %.3f on, stamping %.3f")
                .format(off[0], on[0], off[1], on[1], on[2]),
        )
        stamping.enabled = true
        resizeFrameBuffer(WIDTH, HEIGHT)
    }

    private fun Engine.countWaits(): Map<Boolean, List<Long>> {
        val mesh = crowd().requireComponent<RenderComponent>()
        val trails = scene().meshTrails.store
        val vulkan = device as VulkanDevice
        val stamping = systemManager.getSystem<TrailStampSystem>().orFail().apply { enabled = false }
        val geometry = renderer.renderGraph.getAllPasses().filterIsInstance<GeometryPass>().single()
        val waits = listOf(false, true).associateWith { asks ->
            mesh.receiveTrails = asks
            trails.clear()
            val cpu = ArrayList<Long>()
            val perFrame = List(180) { frame ->
                moveCrowd(frame)
                if (asks) stamping.fixedUpdate(1f / 60f)
                val before = vulkan.queueWaits
                update(0f)
                cpu += geometry.executionTimeNs
                vulkan.queueWaits - before
            }.drop(60)
            val passMs = cpu.drop(60).sorted()[60] / 1e6
            val counts = perFrame.groupingBy { it }.eachCount().toSortedMap()
            println(
                "Queue waits per frame, six sleds, trails $asks: $counts; " +
                    "CPU of the geometry pass %.3f ms".format(passMs),
            )
            perFrame
        }
        assertTrue(trails.tileCount > 40, "six sleds pressed ${trails.tileCount} tiles")
        stamping.enabled = true
        return waits
    }

    @Test
    fun SixBodies_TrailsOnVulkanNeverWaitForTheQueue() {
        val errorsBefore = BackendParityHarness.assumeVulkan()
        var waits = emptyMap<Boolean, List<Long>>()
        val view = ParityView("waits", BackendParityHarness.MAIN, { it in PASSES }) { waits = it.countWaits() }
        BackendParityHarness(File("build/vk29/waits"), WIDTH, HEIGHT)
            .renderAll(::validatedVulkan, gl = false, listOf(view))
        assertEquals(waits.getValue(false), waits.getValue(true), "queue waits per frame, without and with trails")
        BackendParityHarness.assertNoValidationErrorsSince(errorsBefore)
    }

    private var gpuMs = Double.NaN
    private var cpuMs = Double.NaN

    @Test
    fun SixBodies_CostLittle() {
        assumeTrue(glfwInit(), "no GLFW")
        val harness = BackendParityHarness(File("build/ren158/cost"), WIDTH, HEIGHT)
        harness.renderAll({ OpenGlDevice.create() }, gl = true, listOf(cost))
        assertTrue(gpuMs < MAX_COST_MS && cpuMs < MAX_COST_MS, "GPU $gpuMs ms, CPU $cpuMs ms")
    }

    private companion object {
        const val WIDTH = 1280
        const val HEIGHT = 720
        const val MAX_COST_MS = 1.0
        const val SLOPE_DEGREES = 20f
        const val HOUR = 9f
        const val START = -10f
        const val END = 7f
        const val SPEED = 12f
        const val PROBE_Z = -7f
        const val BARE = "bare"
        const val RIDDEN = "ridden"
        const val SMALL = "ridden-small-window"
        const val RESET = "cleared"
        const val ON_UPPER = "runner on the upper piece"
        const val ON_LOWER = "runner on the lower piece"
        const val ON_PROBE = "wide trail"
        const val BESIDE = "wide trail on the piece that does not ask"
        const val VALLEY = "wide trail on the terrain below"
        val COS = cos(Math.toRadians(SLOPE_DEGREES.toDouble())).toFloat()
        val NORMAL: Vector3f = Vector3f(0f, 1f, 0f).rotateX(Math.toRadians(SLOPE_DEGREES.toDouble()).toFloat())
        val PASSES = setOf("ShadowPass", "GeometryPass", "TerrainPass", "TransparentPass")

        fun height(z: Float) = -z * tan(Math.toRadians(SLOPE_DEGREES.toDouble())).toFloat()
    }
}
