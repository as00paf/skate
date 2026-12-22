package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.audio.SurfaceAudioConfig
import com.pafoid.skate.engine.audio.SurfaceZone
import com.pafoid.skate.engine.audio.SurfaceZoneMode
import com.pafoid.skate.engine.audio.WaterAudioConfig
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.AnimationEvent
import com.pafoid.skate.engine.events.SurfaceContact
import com.pafoid.skate.engine.events.SurfaceLanded
import com.pafoid.skate.engine.getComponent
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.openal.AL10.AL_STOPPED
import java.io.File
import kotlin.io.path.createTempDirectory

/** A puddle zone layers its splash over the ground's step, landing and roll; a replace zone swaps the ground out. */
class AudioSurfaceZonesTest {

    private val dir = createTempDirectory("aud34").toFile()
    private val buffers = linkedMapOf<String, Int>()
    private fun clip(set: String): String {
        val path = File(dir, "$set.wav").apply { writeBytes(ByteArray(1)) }.path
        buffers[path] = 100 + buffers.size
        return path
    }

    private val sets = listOf(
        "surface.asphalt.footstep", "surface.asphalt.land", "surface.asphalt.roll",
        "surface.concrete.footstep", "surface.puddle.footstep", "surface.puddle.land", "surface.puddle.roll",
        "surface.gravel.land", "surface.gravel.roll",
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
    private val scene = Scene("zones").apply { isRunning = true }
    private val engine = AudioEngine(logger, al.backend)
    private val system = AudioSystem(engine, logger, assets, cameraManager, eventSystem = events).also {
        it.waterAudio = WaterAudioConfig(enabled = false)
        it.surfaceAudio = SurfaceAudioConfig(clips = sets, minDistance = 50f, maxDistance = 100f)
        it.init(scene)
    }

    @AfterEach
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun zone(surface: String, mode: SurfaceZoneMode, priority: Int = 0): GameObject =
        GameObject("Zone $surface")
            .addComponent(Transform(Vector3f(10f, 0f, 0f), Vector3f(2f, 1f, 1f)))
            .addComponent(SurfaceZone(surface, mode, falloff = 0.5f, priority = priority))
            .also { scene.addChild(it) }

    private fun body(): GameObject = GameObject("Body").addComponent(Transform()).also { scene.addChild(it) }

    private fun frame() = system.update(1f / 60f)

    private fun playing(set: String) = al.sources.values.filter { it.buffer == buffer(set) && it.isPlaying }

    private fun gain(set: String): Float = playing(set).sumOf { it.gain.toDouble() }.toFloat()

    private fun land(x: Float, surface: String? = "asphalt") {
        al.sources.values.forEach { it.state = AL_STOPPED }
        frame()
        events.publish(SurfaceLanded(body(), Vector3f(x, 0f, 0f), speed = 6f, surface = surface))
        frame()
    }

    @Test
    fun LayerZone_PlaysItsLandingOverTheGrounds_WeightedByFalloff() {
        zone("puddle", SurfaceZoneMode.LAYER)
        land(10f)
        val full = gain("surface.asphalt.land")
        assertEquals(1, playing("surface.asphalt.land").size)
        assertEquals(full, gain("surface.puddle.land"), 1e-4f, "deep inside, the splash is as loud as the step")

        land(11.75f)
        assertEquals(full, gain("surface.asphalt.land"), 1e-4f)
        assertEquals(full / 2f, gain("surface.puddle.land"), 1e-3f, "halfway through the falloff")

        land(13f)
        assertEquals(full, gain("surface.asphalt.land"), 1e-4f)
        assertTrue(playing("surface.puddle.land").isEmpty(), "outside the zone")
    }

    @Test
    fun LayerZone_LayersAFootstepMarkerOnTheGround() {
        zone("puddle", SurfaceZoneMode.LAYER)
        val walker = body()
        walker.getComponent<Transform>()?.let {
            it.translation.set(10f, 0f, 0f)
            TransformSystem().updateTransform(it)
        }
        frame()
        events.publish(AnimationEvent(walker, "footstep_r", "walk"))
        frame()
        assertEquals(1, playing("surface.concrete.footstep").size, "no terrain: the default ground")
        assertEquals(1, playing("surface.puddle.footstep").size)
    }

    @Test
    fun ReplaceZone_PlaysItsSurfaceInsteadOfTheGround_AndTheHighestPriorityWins() {
        zone("gravel", SurfaceZoneMode.REPLACE)
        land(10f)
        assertEquals(1, playing("surface.gravel.land").size)
        assertTrue(playing("surface.asphalt.land").isEmpty())

        land(11.9f)
        assertEquals(1, playing("surface.asphalt.land").size, "a one-shot near the rim still hears the ground")
        assertTrue(playing("surface.gravel.land").isEmpty())

        zone("puddle", SurfaceZoneMode.REPLACE, priority = 1)
        land(10f)
        assertEquals(1, playing("surface.puddle.land").size)
        assertTrue(playing("surface.gravel.land").isEmpty())
    }

    @Test
    fun LayerZone_AddsALoopOverTheRoll_ThatFadesOutWhenTheBoardLeaves() {
        zone("puddle", SurfaceZoneMode.LAYER)
        val board = body()
        fun roll(x: Float) {
            events.publish(SurfaceContact(board, Vector3f(x, 0f, 0f), rollSpeed = 8f, surface = "asphalt"))
            frame()
        }
        repeat(60) { roll(5f) }
        val asphalt = playing("surface.asphalt.roll").single()
        val full = asphalt.gain
        assertTrue(playing("surface.puddle.roll").isEmpty())

        repeat(60) { roll(10f) }
        assertTrue(playing("surface.asphalt.roll").single() === asphalt, "the ground keeps its voice")
        assertEquals(full, asphalt.gain, full * 0.01f)
        assertEquals(full, gain("surface.puddle.roll"), full * 0.01f)

        repeat(60) { roll(15f) }
        assertTrue(playing("surface.puddle.roll").isEmpty())
        assertEquals(full, asphalt.gain, full * 0.01f)
    }

    @Test
    fun ReplaceZone_CrossFadesTheRollIntoItsSurface() {
        zone("gravel", SurfaceZoneMode.REPLACE)
        val board = body()
        repeat(60) {
            events.publish(SurfaceContact(board, Vector3f(11.75f, 0f, 0f), rollSpeed = 8f, surface = "asphalt"))
            frame()
        }
        val half = gain("surface.asphalt.roll")
        assertTrue(half > 0f)
        assertEquals(half, gain("surface.gravel.roll"), half * 0.05f, "half asphalt, half gravel at the rim")
    }

    @Test
    fun DisabledZone_IsNotHeard() {
        zone("puddle", SurfaceZoneMode.LAYER).getComponent<SurfaceZone>()?.enabled = false
        land(10f)
        assertEquals(1, playing("surface.asphalt.land").size)
        assertTrue(playing("surface.puddle.land").isEmpty())
    }
}
