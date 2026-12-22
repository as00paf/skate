package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.audio.SurfaceZone
import com.pafoid.skate.engine.audio.SurfaceZoneMode
import com.pafoid.skate.engine.audio.WaterAudioConfig
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.AudioSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.GroundProbeSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.openal.AL10.AL_STOPPED
import java.io.File

class FeatureShowcaseSurfaceZoneAudioTest {

    private val debug = mockk<DebugRenderer>(relaxed = true)
    private val world = NativeLibraryLoader().loadNativeLibrary().let { BulletPhysics3D(debug) }
    private val engine = Engine(referenceOnlyAssets = true)

    @AfterEach
    fun cleanup() {
        engine.destroy()
        world.destroy()
    }

    private val engineRoot: File = generateSequence(File(System.getProperty("user.dir")).absoluteFile) { it.parentFile }
        .first { File(it, "assets/Sounds/Surfaces").isDirectory }

    private fun shipped(reference: String): String {
        val logical = requireNotNull(EngineDefaults.logicalPath(reference)) { "not an engine reference: $reference" }
        return File(engineRoot, "assets/$logical").path
    }

    private val strip = listOf(
        FeatureShowcase.ASPHALT_STRIP, FeatureShowcase.PUDDLE_ZONE, FeatureShowcase.GLASS_ZONE,
        FeatureShowcase.GRAVEL_ZONE, FeatureShowcase.SURFACES_SKATER,
    )

    private class Walk(
        val scene: Scene,
        val skater: GameObject,
        val count: (String, String) -> Int,
        val walk: (Vector3f, Float) -> Unit,
    )

    private fun walkOnTheStrip(): Walk {
        val showcase = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), PrefabsGenerator(engine))
        val scene = Scene("strip")
        strip.forEach { name ->
            scene.addChild(requireNotNull(showcase.findFirstByName(name)) { "no $name in the showcase" })
        }
        val skater = scene.children.single { it.name == FeatureShowcase.SURFACES_SKATER }

        val physics = PhysicsSystem(debug, physics3d = world)
        listOf(TransformSystem(), physics).forEach { engine.systemManager.addSystem(it) }
        engine.systemManager.start()
        engine.systemManager.loadScene(scene)
        val body = requireNotNull(skater.getComponent<RigidBody3D>()) { "the skater has a body" }

        val buffers = HashMap<String, Int>()
        val logger = mockk<LoggerService>(relaxed = true)
        val assets = mockk<AssetsManager>(relaxed = true).also {
            every { it.getSound(any()) } answers {
                SoundBuffer(firstArg()).apply { bufferId = buffers.getOrPut(firstArg()) { 100 + buffers.size } }
            }
        }
        val listener = Transform(Vector3f(zoneCenter(scene, FeatureShowcase.PUDDLE_ZONE)).add(0f, 2f, 3f))
        TransformSystem().updateTransform(listener)
        val cameras = mockk<CameraManager>(relaxed = true).also {
            every { it.camera } returns CameraComponent()
            every { it.transform } returns listener
        }
        val al = FakeAudioBackend()
        val audio = AudioSystem(
            AudioEngine(logger, al.backend), logger, assets, cameras, localPath = ::shipped,
            eventSystem = EventSystem(logger), surfaceQueries = physics.surfaceQueries,
        ).also {
            it.waterAudio = WaterAudioConfig(enabled = false)
            it.init(scene)
        }
        val probe = GroundProbeSystem(physics.groundQueries).also { it.init(scene) }
        scene.isRunning = true
        val dt = 1f / 60f
        fun step(velocity: Vector3f) {
            body.linearVelocity = Vector3f(velocity.x, body.linearVelocity.y, velocity.z)
            body.angularVelocity = Vector3f()
            physics.fixedUpdate(dt)
            physics.onFrame(dt, 1f)
            probe.fixedUpdate(dt)
            audio.update(dt)
        }
        fun count(surface: String, kind: String): Int = buffers
            .filterKeys { it.replace('\\', '/').contains("/$surface/${kind}_") }.values
            .sumOf { id -> al.sources.values.count { it.isPlaying && it.buffer == id } }
        fun walk(from: Vector3f, speed: Float) {
            CharacterBodies.place(body, from, null, Vector3f(), stop = true)
            repeat(40) { step(Vector3f()) }
            al.sources.values.forEach { it.state = AL_STOPPED }
            repeat(80) { step(Vector3f(speed, 0f, 0f)) }
        }
        return Walk(scene, skater, ::count, ::walk)
    }

    private fun zoneCenter(scene: Scene, name: String): Vector3f =
        requireNotNull(scene.children.single { it.name == name }.getComponent<Transform>()).translation

    @Test
    fun ShowcasePuddle_LayersASplashOverEveryAsphaltStep_AndTheGravelZoneReplacesIt() {
        val w = walkOnTheStrip()
        val puddle = w.scene.children.single { it.name == FeatureShowcase.PUDDLE_ZONE }
        assertEquals(SurfaceZone("puddle", SurfaceZoneMode.LAYER, falloff = 0.2f), puddle.getComponent<SurfaceZone>())

        w.walk(Vector3f(zoneCenter(w.scene, FeatureShowcase.PUDDLE_ZONE)).add(-0.8f, 0.05f, 0f), 1.2f)
        val ground = requireNotNull(w.skater.getComponent<GroundStateComponent>())
        assertTrue(ground.isGrounded, "the skater stands on the strip")
        assertEquals("asphalt", ground.groundSurface, "the strip is an asphalt mesh")
        val steps = w.count("asphalt", "footstep")
        assertTrue(steps >= 1, "asphalt steps through the puddle: $steps")
        assertEquals(steps, w.count("puddle", "footstep"), "a splash over every step")
        assertEquals(0, w.count("glass_shards", "footstep") + w.count("gravel", "footstep"))

        w.walk(Vector3f(zoneCenter(w.scene, FeatureShowcase.GRAVEL_ZONE)).add(-0.7f, 0.05f, 0f), 1.2f)
        assertTrue(w.count("gravel", "footstep") >= 1, "gravel steps in the replace zone")
        val replaced = w.count("asphalt", "footstep") + w.count("puddle", "footstep")
        assertEquals(0, replaced, "the gravel replaces the asphalt")
    }
}
