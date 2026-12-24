package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneCamera
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.DayNightCycleComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.environment.OceanRuntime
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.marks.HEIGHT
import com.pafoid.skate.engine.render.marks.MarksGpuStage
import com.pafoid.skate.engine.render.marks.WIDTH
import com.pafoid.skate.engine.render.marks.scene
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.testing.GpuTest
import org.joml.Matrix4f
import org.joml.Vector2f
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File
import kotlin.math.abs

@GpuTest
class CloudShadowGpuTest {
    private val quality = PostProcessConfig.shared.quality
    private val gpu = MarksGpuStage(File("build/ren139"))
    private val frames = LinkedHashMap<String, ByteArray>()

    @AfterEach
    fun restore() {
        PostProcessConfig.shared.quality = quality
        RhiContext.device = null
    }

    private fun Engine.open(clouds: CloudLayerComponent, ground: Engine.(Scene) -> Unit) {
        PostProcessConfig.shared.quality = PostProcessQuality.HIGH
        val scene = Scene("Shadows")
        val sky = Texture(filePath = EngineDefaults.Textures.SKY_HDRI)
        scene.addComponent(EnvironmentComponent(skyTexture = sky, animateInEditor = false))
        SceneCamera.addDefault(SceneSun.addDefaults(scene))
        checkNotNull(scene.getComponent<DayNightCycleComponent>()).timeOfDay = MORNING
        scene.addComponent(clouds)
        sceneManager.openScene(scene, forceSingle = true)
        ground(scene)
        cameraManager.camera.farPlane = FAR
        renderer.renderResources.renderPasses.cloudMarch.settled = true
    }

    private fun Engine.floor(scene: Scene) = scene.addChild(prefabsGenerator.spawnFloor(FLOOR))

    private fun Engine.island(scene: Scene) {
        val island = TerrainComponent(
            sizeMetres = ISLAND, chunkQuads = 32, heightScaleMetres = 120f, recipe = TerrainPreset.ISLAND.recipe(),
            streaming = TerrainStreaming.OFF,
        )
        scene.addChild(GameObject("Island").addComponent(Transform()).addComponent(island))
        update(1f / 60f)
        val ocean = OceanComponent(seaLevel = 0f)
        scene.addChild(GameObject("Ocean").addComponent(ocean))
        ocean.runtime.refresh(ocean, OceanRuntime.findTerrain(scene), null)
        checkNotNull(ocean.runtime.awaitMask())
    }

    private inner class Shot(val pixels: ByteArray, val viewProjection: Matrix4f) {
        fun luma(x: Float, z: Float): Float {
            val p = viewProjection.transform(Vector4f(x, 0f, z, 1f))
            val px = ((p.x / p.w * 0.5f + 0.5f) * WIDTH).toInt()
            val py = ((p.y / p.w * 0.5f + 0.5f) * HEIGHT).toInt()
            check(px in 1 until WIDTH - 1 && py in 1 until HEIGHT - 1) { "($x, $z) is off screen" }
            return (-1..1).flatMap { dy -> (-1..1).map { dx -> luma(pixels, ((py + dy) * WIDTH + px + dx) * 4) } }
                .average().toFloat()
        }
    }

    private fun Engine.shoot(name: String, eye: Vector3f, target: Vector3f): Shot {
        cameraManager.transform.translation.set(eye)
        cameraManager.transform.lookAt(target)
        repeat(3) { update(0f) }
        val pixels = renderer.readFrame()
        val bottomUp = ByteArray(pixels.rgba.size)
        for (y in 0 until HEIGHT) pixels.rgba.copyInto(bottomUp, y * ROW, (HEIGHT - 1 - y) * ROW, (HEIGHT - y) * ROW)
        frames[name] = bottomUp
        val camera = cameraManager.camera
        return Shot(bottomUp, camera.projection.mul(camera.view, Matrix4f()))
    }

    /** How much of the light at (x, z) the clouds leave: the view with their shadows over the one without. */
    private fun Engine.shade(name: String, eye: Vector3f, target: Vector3f): (Float, Float) -> Float {
        val clouds = checkNotNull(scene().getComponent<CloudLayerComponent>())
        clouds.castShadows = false
        val without = shoot("$name-off", eye, target)
        clouds.castShadows = true
        val with = shoot("$name-on", eye, target)
        return { x, z -> with.luma(x, z) / without.luma(x, z).coerceAtLeast(1f) }
    }

    private fun run(body: Engine.() -> Unit) {
        assumeTrue(glfwInit(), "no GLFW")
        gpu.render(listOf(MarksGpuStage.View("run", { it in PASSES }, body)), vulkan = false)
    }

    /** Shadow and sun both fit in the view of the floor. */
    private fun patchy() = CloudLayerComponent(seed = SEED, coverage = 0.4f, shapeScale = 2f, shadowStrength = 1f)

    private fun down(x: Float, z: Float) = Vector3f(x, HIGH, z) to Vector3f(x, 0f, z - 0.01f)

    @Test
    fun IslandAndSea_LieInTheShadowOfTheClouds_OfEitherTier() {
        for (tier in listOf(CloudQuality.VOLUMETRIC, CloudQuality.FLAT)) run {
            open(CloudLayerComponent(tier, seed = SEED, coverage = 0.5f, shadowStrength = 1f)) { island(it) }
            val (eye, target) = Vector3f(0f, 700f, 900f) to Vector3f(0f, 0f, 100f)
            shade(tier.name, eye, target)
            gpu.save("shadow", frames)
            val on = frames.getValue("$tier-on")
            val off = frames.getValue("$tier-off")
            val land = (0 until WIDTH * HEIGHT).filter { green(off, it * 4) }
            val sea = (0 until WIDTH * HEIGHT / 3).filter { blue(off, it * 4) }
            for ((name, pixels) in listOf("land" to land, "sea" to sea)) {
                assertTrue(pixels.size > 5_000, "$tier $name: ${pixels.size} pixels")
                val darker = pixels.count { luma(on, it * 4) < luma(off, it * 4) * 0.85f }
                assertTrue(darker > pixels.size / 20, "$tier $name: $darker of ${pixels.size} in shadow")
            }
            val brighter = (0 until WIDTH * HEIGHT).count { luma(on, it * 4) > luma(off, it * 4) + 3 }
            assertTrue(brighter == 0, "$tier: $brighter pixels brighter with shadows")
        }
    }

    @Test
    fun Shadows_StayWhereTheyAre_WhenTheCameraMoves() = run {
        open(patchy()) { floor(it) }
        val points = (-4..4).flatMap { x -> (-4..4).map { z -> x * 50f to z * 50f } }
        val (eye, target) = down(0f, 0f)
        val still = shade("still", eye, target)
        val expected = points.map { (x, z) -> still(x, z) }
        gpu.save("swim", frames)
        val range = expected.max() - expected.min()
        assertTrue(range > 5 * TOLERANCE, "shadows and sun differ by $range")
        for (moved in listOf(7f, 20f, 45f)) {
            val (movedEye, movedTarget) = down(moved, -moved)
            val seen = shade("moved-$moved", movedEye, movedTarget)
            val worst = points.indices.maxOf { abs(seen(points[it].first, points[it].second) - expected[it]) }
            assertTrue(worst < TOLERANCE, "camera moved $moved m: a shadow changed by $worst")
        }
    }

    @Test
    fun Shadows_DriftWithTheWind() = run {
        val clouds = patchy().apply { evolutionSpeed = 0f }
        open(clouds) { floor(it) }
        val env = checkNotNull(scene().getComponent<EnvironmentComponent>())
        val (eye, target) = down(0f, 0f)
        env.runtime.replayTime = 0f
        val before = shade("wind-0", eye, target)
        env.runtime.replayTime = 10f
        val after = shade("wind-10", eye, target)
        val carry = clouds.windVelocity(env, Vector2f()).mul(10f)
        val points = (-4..4).flatMap { x -> (-4..4).map { z -> x * 40f to z * 40f } }
        val carried = points.maxOf { (x, z) -> abs(after(x + carry.x, z + carry.y) - before(x, z)) }
        val stayed = points.maxOf { (x, z) -> abs(after(x, z) - before(x, z)) }
        assertTrue(carried < TOLERANCE, "a shadow carried with the wind changed by $carried")
        assertTrue(stayed > 0.1f, "the shadows moved: $stayed")
    }

    @Test
    fun AShadow_LiesUnderTheCloudBetweenItAndTheSun() = run {
        open(patchy()) { floor(it) }
        val (eye, target) = down(0f, 0f)
        val shade = shade("under", eye, target)
        val points = (-10..10).flatMap { x -> (-5..5).map { z -> x * 50f to z * 50f } }
            .sortedBy { (x, z) -> shade(x, z) }
        val toSun = towards(SceneSun.of(scene()), Vector3f())
        fun sky(point: Pair<Float, Float>, name: String): Double {
            val at = Vector3f(point.first, 2f, point.second)
            val clouds = checkNotNull(scene().getComponent<CloudLayerComponent>())
            fun brightness(name: String): Double {
                shoot(name, at, Vector3f(toSun).mul(100f).add(at))
                return luma(frames.getValue(name), (HEIGHT / 2 * WIDTH + WIDTH / 2) * 4).toDouble()
            }
            clouds.enabled = false
            val clear = brightness("$name-clear")
            clouds.enabled = true
            return abs(brightness(name) - clear)
        }
        val dark = points.take(3).mapIndexed { i, p -> sky(p, "dark-$i") }
        val bright = points.takeLast(3).mapIndexed { i, p -> sky(p, "bright-$i") }
        gpu.save("under", frames)
        assertTrue(dark.min() > bright.max(), "from the shadows $dark, from the sunlight $bright")
    }

    private fun byte(rgba: ByteArray, i: Int) = rgba[i].toInt() and 0xFF

    private fun luma(rgba: ByteArray, i: Int): Float =
        0.2126f * byte(rgba, i) + 0.7152f * byte(rgba, i + 1) + 0.0722f * byte(rgba, i + 2)

    private fun green(rgba: ByteArray, i: Int) = byte(rgba, i + 1) > byte(rgba, i + 2) + 10

    private fun blue(rgba: ByteArray, i: Int) = byte(rgba, i + 2) > byte(rgba, i) + 10

    private companion object {
        val PASSES = setOf(
            "ShadowPass", "CloudShadowPass", "GeometryPass", "TerrainPass", "WaterPass", "CloudMarchPass",
            "CloudCompositePass",
        )
        const val MORNING = 10f
        const val SEED = 4242
        const val FAR = 6000f
        const val FLOOR = 4000
        const val HIGH = 700f

        /** Of the light at a point. */
        const val TOLERANCE = 0.03f
        const val ISLAND = 1024f
        const val ROW = WIDTH * 4
    }
}
