package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.audio.SurfaceAudioConfig
import com.pafoid.skate.engine.audio.WaterAudioConfig
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.AnimationEvent
import com.pafoid.skate.engine.events.SurfaceContact
import com.pafoid.skate.engine.events.SurfaceLanded
import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.FakeBodyHandle
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.LayerRule
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.TerrainWeights
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.openal.AL10.AL_STOPPED
import java.io.File
import kotlin.io.path.createTempDirectory

/**
 * Footsteps from animation markers and landings play the set of the surface under them, and a board's roll loop
 * cross-fades between sand and rock at their border, on a fake OpenAL device.
 */
class AudioSurfaceSoundsTest {

    private val dir = createTempDirectory("aud19").toFile()

    /** One temp clip per set, each with its own buffer id so the fake sources tell them apart. */
    private val buffers = linkedMapOf<String, Int>()
    private fun clip(set: String): String {
        val path = File(dir, "$set.wav").apply { writeBytes(ByteArray(1)) }.path
        buffers[path] = 100 + buffers.size
        return path
    }

    private val sets = listOf(
        "surface.sand.footstep", "surface.rock.footstep", "surface.sand.land", "surface.coping.land",
        "surface.sand.roll", "surface.rock.roll", "surface.sand.slide", "surface.rock.slide", "surface.coping.grind",
    ).associateWith { listOf(clip(it)) }

    private fun buffer(set: String): Int = buffers.getValue(sets.getValue(set).single())

    private val al = FakeAudioBackend()
    private val logger = mockk<LoggerService>(relaxed = true)
    private val camera = Transform()
    private val cameraManager = mockk<CameraManager>(relaxed = true).also {
        every { it.camera } returns CameraComponent()
        every { it.transform } returns camera
    }
    private val assets = mockk<AssetsManager>(relaxed = true).also {
        every { it.getSound(any()) } answers { SoundBuffer(firstArg()).apply { bufferId = buffers[firstArg()] ?: 1 } }
    }
    private val events = EventSystem(logger)
    private val transforms = TransformSystem()
    private val scene = Scene("surfaces").apply { isRunning = true }
    private val queries = SurfaceQueries()
    private val system = AudioSystem(
        AudioEngine(logger, al.backend), logger, assets, cameraManager, eventSystem = events, surfaceQueries = queries,
    ).also {
        it.waterAudio = WaterAudioConfig(enabled = false)
        it.surfaceAudio = SurfaceAudioConfig(clips = sets, minDistance = 50f, maxDistance = 100f)
        it.init(scene)
    }

    /**
     * A flat 16 m terrain at the origin: chunk (0, 0) covers -8..0 on both axes with sample i at x = -8 + i. Columns
     * 0..2 are sand (layer 0), 3..8 rock (layer 2): x = -5.5 is half and half, x <= -6 sand, x >= -5 rock.
     */
    init {
        val terrain = TerrainComponent(sizeMetres = 16f, sampleSpacing = 1f, chunkQuads = 8).apply {
            recipe = TerrainPreset.FLAT.recipe()
            biomes.clear()
            biomes += Biome("all", layerRules = listOf(LayerRule(layer = 0)))
            runtime.ensureBuilt(key(1L), parallel = false)
        }
        val chunk = terrain.runtime.chunk(0, 0).orFail()
        val n = chunk.chunkQuads + 1
        for (j in 0 until n) for (i in 3 until n) {
            val o = (j * n + i) * TerrainWeights.LAYERS
            for (l in 0 until TerrainWeights.LAYERS) chunk.splat.orFail()[o + l] = 0
            chunk.splat.orFail()[o + 2] = 255.toByte()
        }
        queries.addTerrain(terrain.runtime, terrain.effectiveLayers(), 0f, 0f, 0f)
    }

    @AfterEach
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun frame() {
        scene.children.forEach { go -> go.getComponent<Transform>()?.let { transforms.updateTransform(it) } }
        transforms.updateTransform(camera)
        system.update(1f / 60f)
    }

    private fun walker(at: Vector3f): GameObject =
        GameObject("Walker").addComponent(Transform(at)).also { scene.addChild(it) }

    private fun playing(set: String) = al.sources.values.filter { it.buffer == buffer(set) && it.isPlaying }

    @Test
    fun FootstepMarker_PlaysTheFootstepSetOfTheSurfaceUnderTheCharacter() {
        val walker = walker(Vector3f(-7f, 0f, -4f))
        frame()
        events.publish(AnimationEvent(walker, "footstep_l", "walk"))
        events.publish(AnimationEvent(walker, "wave", "walk")) // not a footstep
        frame()
        val step = playing("surface.sand.footstep").single()
        assertFalse(step.looping)
        assertFalse(step.relative)
        assertEquals(Vector3f(-7f, 0f, -4f), step.position)
        assertTrue(playing("surface.rock.footstep").isEmpty())
        assertEquals(1, al.sources.size)

        walker.requireComponent<Transform>().translation.set(-3f, 0f, -4f)
        frame()
        events.publish(AnimationEvent(walker, "footstep_r", "walk"))
        frame()
        assertEquals(1, playing("surface.rock.footstep").size)

        al.sources.values.forEach { it.state = AL_STOPPED }
        frame()
        assertTrue(al.sources.isEmpty())
    }

    @Test
    fun Landing_UsesTheGivenSurface_OrTheGround_AndIsLouderWhenHarder() {
        events.publish(SurfaceLanded(walker(Vector3f()), Vector3f(-7f, 0f, -4f), speed = 0.5f))
        frame()
        val soft = playing("surface.sand.land").single().gain

        events.publish(SurfaceLanded(walker(Vector3f()), Vector3f(-7f, 0f, -4f), speed = 9f))
        frame()
        val hard = playing("surface.sand.land").maxOf { it.gain }
        assertTrue(hard > soft * 2f, "soft $soft, hard $hard")

        events.publish(SurfaceLanded(walker(Vector3f()), Vector3f(-7f, 0f, -4f), speed = 3f, surface = "coping"))
        frame()
        assertEquals(1, playing("surface.coping.land").size)
    }

    @Test
    fun SlidingRunnersAndLandings_FollowThePlayersEffectsVolume() {
        val at = Vector3f(-7f, 0f, -4f)
        val sled = walker(at)
        fun slide() = repeat(60) {
            events.publish(SurfaceContact(sled, at, rollSpeed = 0f, slideSpeed = 8f, grounded = true))
            frame()
        }
        fun land(): Float {
            events.publish(SurfaceLanded(sled, at, speed = 9f))
            frame()
            val landing = playing("surface.sand.land").single()
            landing.state = AL_STOPPED
            return landing.gain
        }
        slide()
        val loud = playing("surface.sand.slide").single().gain
        val loudLanding = land()

        val effects = system.audioEngine.mixer.bus(BusId.SFX)
        effects.playerVolume = 0.25f
        slide()
        assertEquals(loud * 0.25f, playing("surface.sand.slide").single().gain, 1e-4f)
        assertEquals(loudLanding * 0.25f, land(), 1e-4f)

        effects.playerVolume = 0f
        slide()
        assertEquals(0f, playing("surface.sand.slide").single().gain)
        effects.playerVolume = 1f
        slide()
        assertEquals(loud, playing("surface.sand.slide").single().gain, 1e-4f)
    }

    private class Runner(val go: GameObject, val ground: GroundStateComponent, val body: FakeBodyHandle) {
        fun stand(standing: Boolean) {
            ground.ground = GroundInfo(found = true, distance = 0f, grounded = standing)
        }
    }

    private fun runner(at: Vector3f, velocity: Vector3f = Vector3f(), surface: String? = null): Runner {
        val body = FakeBodyHandle(at, linearVelocity = Vector3f(velocity))
        val ground = GroundStateComponent().also { it.groundSurface = surface }
        val go = GameObject("Runner").addComponent(Transform(at))
            .addComponent(RigidBody3D(80f).also { it.rawBody = body })
            .addComponent(ground)
        scene.addChild(go)
        return Runner(go, ground, body).also { it.stand(true) }
    }

    @Test
    fun FootstepMarker_OnACharacter_PlaysTheMeshUnderItsFeet_NotTheTerrainBelow() {
        val runner = runner(Vector3f(-7f, 4f, -4f), surface = "rock")
        val model = GameObject("Model").addComponent(Transform())
        runner.go.addChild(model)
        frame()
        events.publish(AnimationEvent(model, "footstep_l", "run"))
        frame()
        assertEquals(1, playing("surface.rock.footstep").size)
        assertTrue(playing("surface.sand.footstep").isEmpty())

        runner.ground.groundSurface = null
        events.publish(AnimationEvent(model, "footstep_r", "run"))
        frame()
        assertEquals(1, playing("surface.sand.footstep").size)
    }

    @Test
    fun FootstepMarker_IsLouderWhenRunning() {
        val runner = runner(Vector3f(-7f, 0f, -4f))
        events.publish(AnimationEvent(runner.go, "footstep", "walk"))
        frame()
        val slow = playing("surface.sand.footstep").single().gain
        al.sources.values.forEach { it.state = AL_STOPPED }
        frame()

        runner.body.linearVelocity = Vector3f(7f, 0f, 0f)
        events.publish(AnimationEvent(runner.go, "footstep", "run"))
        frame()
        val fast = playing("surface.sand.footstep").single().gain
        assertTrue(fast > slow * 2f, "slow $slow, fast $fast")
    }

    @Test
    fun RunnerWithoutMarkers_StepsByStride_OnTheSurfaceUnderIt() {
        runner(Vector3f(-7f, 4f, -4f), velocity = Vector3f(3f, 0f, 0f), surface = "rock")
        repeat(60) { frame() }
        assertEquals(3, playing("surface.rock.footstep").size)
        assertTrue(playing("surface.sand.footstep").isEmpty())
    }

    @Test
    fun RunnerStandingStill_Mounted_OrWithCharacterFootstepsOff_MakesNoSteps() {
        runner(Vector3f(-7f, 0f, -4f))
        val rider = runner(Vector3f(-7f, 0f, -4f), velocity = Vector3f(3f, 0f, 0f))
        rider.go.addComponent(MountRiderComponent(startMounted = true))
        repeat(60) { frame() }
        assertTrue(al.sources.isEmpty())

        checkNotNull(rider.go.getComponent<MountRiderComponent>()).mounted = false
        system.surfaceAudio = system.surfaceAudio.copy(characterFootsteps = false)
        repeat(60) { frame() }
        assertTrue(al.sources.isEmpty())
    }

    @Test
    fun RunnerTouchingDownAfterAFall_PlaysTheLandingSet() {
        val runner = runner(Vector3f(-7f, 0f, -4f))
        frame()
        runner.stand(false)
        runner.body.linearVelocity = Vector3f(0f, -8f, 0f)
        repeat(30) { frame() }
        assertTrue(al.sources.isEmpty())

        runner.stand(true)
        runner.body.linearVelocity = Vector3f()
        frame()
        assertEquals(1, playing("surface.sand.land").size)
        assertTrue(playing("surface.sand.footstep").isEmpty())
    }

    private fun roll(board: GameObject, x: Float, speed: Float = 8f, grounded: Boolean = true, slide: Float = 0f) {
        events.publish(SurfaceContact(board, Vector3f(x, 0f, -4f), rollSpeed = speed, slideSpeed = slide, grounded = grounded))
        frame()
    }

    private fun rollGain(set: String): Float = playing(set).sumOf { it.gain.toDouble() }.toFloat()

    @Test
    fun RollLoop_CrossFadesBetweenSandAndRock_AtTheirBorder() {
        val board = walker(Vector3f())
        repeat(60) { roll(board, -7f) }
        val sand = playing("surface.sand.roll").single()
        assertTrue(sand.looping)
        assertTrue(playing("surface.rock.roll").isEmpty())
        val full = sand.gain

        repeat(60) { roll(board, -5.5f) }
        assertEquals(1, playing("surface.sand.roll").size, "the same sand voice, not a restart")
        assertTrue(playing("surface.sand.roll").single() === sand)
        val rock = playing("surface.rock.roll").single()
        assertEquals(full / 2f, sand.gain, full * 0.05f)
        assertEquals(full / 2f, rock.gain, full * 0.05f)

        roll(board, -3f)
        assertTrue(sand.gain > 0f, "fades, does not cut")
        repeat(60) { roll(board, -3f) }
        assertTrue(playing("surface.sand.roll").isEmpty())
        assertEquals(full, rollGain("surface.rock.roll"), full * 0.01f)
    }

    @Test
    fun RollLoop_PitchesWithSpeed_AndIsQuieterWhenSlow() {
        val board = walker(Vector3f())
        repeat(60) { roll(board, -7f, speed = 2f) }
        val slow = playing("surface.sand.roll").single()
        val slowGain = slow.gain
        val slowPitch = slow.pitch
        repeat(60) { roll(board, -7f, speed = 8f) }
        assertTrue(slow.gain > slowGain * 2f)
        assertTrue(slow.pitch > slowPitch)
    }

    @Test
    fun RollLoop_FadesOutInTheAir_AndWhenTheBodyStopsReporting() {
        val board = walker(Vector3f())
        repeat(30) { roll(board, -7f) }
        repeat(60) { roll(board, -7f, grounded = false) }
        assertTrue(playing("surface.sand.roll").isEmpty(), "airborne")

        repeat(30) { roll(board, -7f) }
        assertEquals(1, playing("surface.sand.roll").size)
        repeat(90) { frame() } // no more contacts
        assertTrue(al.sources.isEmpty())
    }

    @Test
    fun SlideLoop_PlaysTheStrongestSurface_ForSidewaysSpeed() {
        val board = walker(Vector3f())
        repeat(60) { roll(board, -3f, speed = 4f, slide = 0f) }
        assertTrue(playing("surface.rock.slide").isEmpty())
        repeat(60) { roll(board, -3f, speed = 4f, slide = 5f) }
        assertEquals(1, playing("surface.rock.slide").size)
        assertTrue(playing("surface.sand.slide").isEmpty())
    }

    private fun grind(board: GameObject, speed: Float, surface: String?) {
        events.publish(SurfaceContact(board, Vector3f(-3f, 0f, -4f), 0f, surface = surface, grindSpeed = speed))
        frame()
    }

    @Test
    fun GrindLoop_PlaysTheRailsGrindSet_PitchedBySpeed_AndFadesWhenTheGrindEnds() {
        val board = walker(Vector3f())
        repeat(60) { grind(board, speed = 2f, surface = "coping") }
        val loop = playing("surface.coping.grind").single()
        assertTrue(loop.looping)
        assertTrue(playing("surface.rock.roll").isEmpty(), "no roll on a grind")
        val slowPitch = loop.pitch
        val slowGain = loop.gain
        repeat(60) { grind(board, speed = 6f, surface = "coping") }
        assertTrue(loop.pitch > slowPitch)
        assertTrue(loop.gain > slowGain)

        repeat(60) { roll(board, -3f, speed = 4f) }
        assertTrue(playing("surface.coping.grind").isEmpty(), "back on the wheels")
        assertEquals(1, playing("surface.rock.roll").size)
    }

    @Test
    fun GrindLoop_OnASurfaceWithoutAGrindSet_PlaysItsSlide() {
        val board = walker(Vector3f())
        repeat(60) { grind(board, speed = 5f, surface = null) }
        assertEquals(1, playing("surface.rock.slide").size, "rock terrain under the ledge: rock's slide")
    }

    @Test
    fun StopPlay_ReleasesEverySurfaceVoice() {
        val board = walker(Vector3f())
        repeat(30) { roll(board, -7f) }
        assertTrue(al.sources.isNotEmpty())
        scene.isRunning = false
        frame()
        assertTrue(al.sources.isEmpty())
    }
}
