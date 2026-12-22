package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.AudioSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.events.SurfaceContact
import com.pafoid.skate.engine.gameplay.skate.player.SkateState
import com.pafoid.skate.engine.gameplay.skate.player.SkateSurfaceAudioSystem
import com.pafoid.skate.engine.gameplay.skate.player.skater
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import io.mockk.every
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class MainSceneGrindAudioTest {

    private val debug = mockk<DebugRenderer>(relaxed = true)
    private val world = NativeLibraryLoader().loadNativeLibrary().let { BulletPhysics3D(debug) }
    private val engine = Engine(referenceOnlyAssets = true)

    @AfterEach
    fun cleanup() {
        engine.destroy()
        world.destroy()
    }

    private fun shipped(reference: String): String {
        val logical = requireNotNull(EngineDefaults.logicalPath(reference)) { "not an engine reference: $reference" }
        return File(engineRoot, "assets/$logical").path
    }

    private val engineRoot: File = generateSequence(File(System.getProperty("user.dir")).absoluteFile) { it.parentFile }
        .first { File(it, "assets/Sounds/Surfaces").isDirectory }

    @Test
    fun MainScenePark_GrindingTheStreetRail_PlaysTheMetalGrindLoop() {
        val physics = PhysicsSystem(debug, physics3d = world)
        listOf(TransformSystem(), physics).forEach { engine.systemManager.addSystem(it) }
        engine.systemManager.start()
        val scene = Scene("MainScene")
        PrefabsGenerator(engine).spawnDefaultsSync().forEach { scene.addChild(it) }
        engine.systemManager.loadScene(scene)
        val skater = scene.children.single { it.name == "Skater" }
        val rail = scene.children.single { it.name == "Street_Rail" }
        val board = scene.children.single { it.name == skater.skater.rider.mountTargetName }

        val buffers = HashMap<String, Int>()
        val logger = mockk<LoggerService>(relaxed = true)
        val assets = mockk<AssetsManager>(relaxed = true).also {
            every { it.getSound(any()) } answers {
                SoundBuffer(firstArg()).apply { bufferId = buffers.getOrPut(firstArg()) { 100 + buffers.size } }
            }
        }
        val listener = Transform(Vector3f(rail.worldPosition).add(0f, 1.5f, -2f))
        val cameras = mockk<CameraManager>(relaxed = true).also {
            every { it.camera } returns CameraComponent()
            every { it.transform } returns listener
        }
        val al = FakeAudioBackend()
        val events = EventSystem(logger)
        val contacts = ArrayList<SurfaceContact>()
        events.subscribe<SurfaceContact> { contacts += it }
        val audio = AudioSystem(
            AudioEngine(logger, al.backend), logger, assets, cameras, localPath = ::shipped, eventSystem = events,
            surfaceQueries = physics.surfaceQueries,
        ).also {
            it.waterAudio = WaterAudioConfig(enabled = false)
            it.init(scene)
        }
        val boardAudio = SkateSurfaceAudioSystem(physics.groundQueries, events).also { it.init(scene) }
        scene.isRunning = true
        val dt = 1f / 60f
        repeat(30) { physics.fixedUpdate(dt) }

        skater.skater.mounted = true
        board.setWorldPose(Vector3f(rail.worldPosition).add(0f, 0.65f, 0f), Quaternionf())
        val body = requireNotNull(skater.getComponent<RigidBody3D>()) { "the skater has a body" }
        body.linearVelocity = Vector3f(0f, 0f, 4f)
        requireNotNull(skater.getComponent<SkateStateComponent>()) { "the skater skates" }.state = SkateState.GRIND
        repeat(30) {
            boardAudio.fixedUpdate(dt)
            audio.update(dt)
        }

        val grind = contacts.last()
        assertTrue(grind.grounded, "the board is on the rail")
        assertEquals("metal", grind.surface)
        assertEquals(4f, grind.grindSpeed, 0.01f)

        val clip = shipped("engine:Sounds/Surfaces/metal/grind_01.wav")
        val loop = al.sources.values.filter { it.isPlaying && it.buffer == buffers[clip] }
        assertEquals(1, loop.size, "one metal grind loop: ${buffers.keys}")
        assertTrue(loop.single().looping && loop.single().gain > 0f)
        val roll = buffers[shipped("engine:Sounds/Surfaces/metal/roll_01.wav")]
        assertTrue(al.sources.values.none { it.isPlaying && it.buffer == roll }, "no roll on a grind")
    }
}
