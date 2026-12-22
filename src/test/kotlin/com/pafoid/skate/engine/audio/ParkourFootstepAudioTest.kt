package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.AudioSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.GroundProbeSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.templates.ParkourTemplate
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.openal.AL10.AL_STOPPED
import java.io.File

class ParkourFootstepAudioTest {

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

    @Test
    fun ParkourRunner_StepsAndLands_OnTheFloorsSurface() {
        val physics = PhysicsSystem(debug, physics3d = world)
        listOf(TransformSystem(), physics).forEach { engine.systemManager.addSystem(it) }
        engine.systemManager.start()
        val scene = ParkourTemplate.course(PrefabsGenerator(engine))
        engine.systemManager.loadScene(scene)
        val runner = scene.children.single { it.name == ParkourTemplate.RUNNER }
        val body = requireNotNull(runner.getComponent<CharacterBody3D>()) { "the runner has a character body" }
        val ground = requireNotNull(runner.getComponent<GroundStateComponent>())

        val buffers = HashMap<String, Int>()
        val logger = mockk<LoggerService>(relaxed = true)
        val assets = mockk<AssetsManager>(relaxed = true).also {
            every { it.getSound(any()) } answers {
                SoundBuffer(firstArg()).apply { bufferId = buffers.getOrPut(firstArg()) { 100 + buffers.size } }
            }
        }
        val listener = Transform(Vector3f(ParkourTemplate.START).add(0f, 2f, 3f))
        val cameras = mockk<CameraManager>(relaxed = true).also {
            every { it.camera } returns CameraComponent()
            every { it.transform } returns listener
        }
        val al = FakeAudioBackend()
        val audio = AudioSystem(
            AudioEngine(logger, al.backend), logger, assets, cameras, localPath = ::shipped,
            eventSystem = EventSystem(logger),
            surfaceQueries = physics.surfaceQueries,
        ).also {
            it.waterAudio = WaterAudioConfig(enabled = false)
            it.init(scene)
        }
        val probe = GroundProbeSystem(physics.groundQueries).also { it.init(scene) }
        scene.isRunning = true
        val dt = 1f / 60f
        fun step(velocity: Vector3f? = null) {
            velocity?.let { v -> body.linearVelocity = Vector3f(v.x, body.linearVelocity.y, v.z) }
            physics.fixedUpdate(dt)
            probe.fixedUpdate(dt)
            audio.update(dt)
        }
        fun count(surface: String, kind: String): Int = buffers
            .filterKeys { it.replace('\\', '/').contains("/$surface/${kind}_") }.values
            .sumOf { id -> al.sources.values.count { it.isPlaying && it.buffer == id } }

        repeat(30) { step() }
        assertTrue(ground.isGrounded, "the runner stands at the start")
        assertEquals("concrete", ground.groundSurface, "the course floor is a mesh with the default material")
        assertTrue(al.sources.isEmpty(), "standing still is silent")

        repeat(60) { step(Vector3f(0f, 0f, -4f)) }
        val steps = count("concrete", "footstep")
        assertTrue(steps in 2..6, "stride footsteps on concrete: $steps, clips ${buffers.keys}")
        assertEquals(0, count("concrete", "land"))

        al.sources.values.forEach { it.state = AL_STOPPED }
        step(Vector3f())
        body.linearVelocity = Vector3f(0f, 7f, 0f)
        repeat(120) { step(Vector3f()) }
        assertTrue(ground.isGrounded, "back on the floor")
        assertEquals(1, count("concrete", "land"), "one landing: ${buffers.keys}")
    }
}
