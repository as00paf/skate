package com.pafoid.skate.templates

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.audio.WaterAudioConfig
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
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.openal.AL10.AL_STOPPED
import java.io.File

/**
 * The Parkour course's blocks have their own surfaces (metal roofs, wooden crates, concrete ledges, a gravel
 * patch), and walking on each one plays that surface's footsteps, through real Bullet physics, the ground probe and
 * the audio system on a fake audio device.
 */
class ParkourSurfacesTest {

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

    /** A block to walk on: where to stand on its top, the way to walk, and the surface it must sound like. */
    private data class Walk(val block: String, val surface: String, val x: Float, val z: Float, val velocity: Vector3f)

    private fun across(block: String, surface: String) = ParkourTemplate.COURSE.single { it.name == block }.let {
        Walk(block, surface, -6f, it.center.z, Vector3f(4f, 0f, 0f))
    }

    private val walks = listOf(
        across("Floor", "concrete"),
        across(ParkourTemplate.GRAVEL_PATCH, "gravel"),
        across(ParkourTemplate.VAULT, "wood"),
        across(ParkourTemplate.LEDGE, "concrete"),
        across(ParkourTemplate.WALL_RUN, "brick"),
        across(ParkourTemplate.SHIMMY_ROOF, "metal"),
        across(ParkourTemplate.CLIMB_WALL, "wood"),
        across(ParkourTemplate.LADDER_PLATFORM, "metal"),
        Walk(ParkourTemplate.BALANCE, "wood", 0f, ParkourTemplate.BALANCE_Z - 1f, Vector3f(0f, 0f, -3f)),
    )

    /** The footstep clips playing now, counted per surface folder (`Surfaces/<surface>/footstep_*`). */
    private fun playingFootsteps(buffers: Map<String, Int>, al: FakeAudioBackend): Map<String, Int> = buffers.entries
        .map { it.key.replace('\\', '/') to it.value }
        .filter { (path, _) -> path.contains("/footstep_") }
        .groupBy { (path, _) -> path.substringBeforeLast("/footstep_").substringAfterLast('/') }
        .mapValues { (_, clips) -> clips.sumOf { (_, id) -> playing(al, id) } }
        .filterValues { it > 0 }

    private fun playing(al: FakeAudioBackend, buffer: Int) =
        al.sources.values.count { it.isPlaying && it.buffer == buffer }

    @Test
    fun CourseBlocks_ResolveToTheirOwnSurfaces() {
        val scene = ParkourTemplate.course(PrefabsGenerator(engine))
        val expected = walks.associate { it.block to it.surface } + mapOf(
            ParkourTemplate.POOL_EDGE to "tile", ParkourTemplate.POLE to "metal", ParkourTemplate.BARS to "metal",
            ParkourTemplate.SWING to "metal", ParkourTemplate.SIDE_WALL to "brick",
            ParkourTemplate.STEP_UP to "concrete", ParkourTemplate.DROP to "concrete",
            ParkourTemplate.SHIMMY_WALL to "concrete", ParkourTemplate.LADDER to "metal",
        )
        expected.forEach { (block, surface) ->
            val go = scene.children.single { it.name == block }
            assertEquals(surface, SurfaceQueries.surfaceOfMesh(go).id, block)
        }
        ParkourTemplate.COURSE.forEach { box ->
            val go = scene.children.single { it.name == box.name }
            assertEquals(box.surface, SurfaceQueries.surfaceOfMesh(go).id, box.name)
        }
        val surfaces = ParkourTemplate.COURSE.map { it.surface }.toSet()
        assertTrue(surfaces.containsAll(listOf("concrete", "gravel", "wood", "metal")), "$surfaces")
    }

    @Test
    fun WalkingEachBlock_PlaysItsOwnSurfacesFootsteps() {
        val physics = PhysicsSystem(debug, physics3d = world)
        listOf(TransformSystem(), physics).forEach { engine.systemManager.addSystem(it) }
        engine.systemManager.start()
        val scene = ParkourTemplate.course(PrefabsGenerator(engine))
        engine.systemManager.loadScene(scene)
        val runner = scene.children.single { it.name == ParkourTemplate.RUNNER }
        val body = requireNotNull(runner.getComponent<CharacterBody3D>())
        val ground = requireNotNull(runner.getComponent<GroundStateComponent>())
        val transform = requireNotNull(runner.getComponent<Transform>())

        val buffers = HashMap<String, Int>()
        val logger = mockk<LoggerService>(relaxed = true)
        val assets = mockk<AssetsManager>(relaxed = true).also {
            every { it.getSound(any()) } answers {
                SoundBuffer(firstArg()).apply { bufferId = buffers.getOrPut(firstArg()) { 100 + buffers.size } }
            }
        }
        val listener = Transform(Vector3f(ParkourTemplate.START))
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
        fun step(velocity: Vector3f) {
            body.linearVelocity = Vector3f(velocity.x, body.linearVelocity.y, velocity.z)
            physics.fixedUpdate(dt)
            probe.fixedUpdate(dt)
            listener.translation.set(transform.translation).add(0f, 2f, 3f)
            audio.update(dt)
        }
        fun footsteps() = playingFootsteps(buffers, al)

        walks.forEach { walk ->
            val box = ParkourTemplate.COURSE.single { it.name == walk.block }
            transform.translation.set(walk.x, box.max.y + 0.05f, walk.z)
            body.linearVelocity = Vector3f()
            physics.teleport(runner)
            repeat(30) { step(Vector3f()) }
            assertTrue(ground.isGrounded, "${walk.block}: the runner stands on it")
            assertEquals(walk.surface, ground.groundSurface, "${walk.block}: the probe reads its surface")
            al.sources.values.forEach { it.state = AL_STOPPED }

            repeat(60) { step(walk.velocity) }
            val heard = footsteps()
            assertTrue((heard[walk.surface] ?: 0) >= 2, "${walk.block}: ${walk.surface} footsteps, heard $heard")
            assertEquals(setOf(walk.surface), heard.keys, "${walk.block}: only ${walk.surface} footsteps")
            al.sources.values.forEach { it.state = AL_STOPPED }
        }
    }
}
