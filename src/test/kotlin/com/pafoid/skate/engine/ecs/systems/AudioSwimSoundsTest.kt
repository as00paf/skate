package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.audio.SwimAudioConfig
import com.pafoid.skate.engine.audio.WaterAudioConfig
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.events.AnimationEvent
import com.pafoid.skate.engine.events.BreathChanged
import com.pafoid.skate.engine.events.SwimSurfaced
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

/** AUD-23 (GPL-29 §6A, §7): strokes, the underwater ambience, the gasp and the heartbeat. */
class AudioSwimSoundsTest {

    private val dir = createTempDirectory("aud23").toFile()
    private val buffers = linkedMapOf<String, Int>()
    private fun clip(name: String): String {
        val path = File(dir, "$name.wav").apply { writeBytes(ByteArray(1)) }.path
        buffers[path] = 300 + buffers.size
        return path
    }

    private val stroke = clip("stroke")
    private val ambience = clip("ambience")
    private val gasp = clip("gasp")
    private val heartbeat = clip("heartbeat")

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
    private val scene = Scene("swim").apply { isRunning = true }
    private val system = AudioSystem(AudioEngine(logger, al.backend), logger, assets, cameraManager, eventSystem = events).also {
        it.waterAudio = WaterAudioConfig(enabled = false)
        it.swimAudio = SwimAudioConfig(
            strokeClips = listOf(stroke), underwaterAmbienceClip = ambience, gaspClips = listOf(gasp), heartbeatClip = heartbeat,
            // Full volume everywhere in the test
            strokeMinDistance = 100f, strokeMaxDistance = 200f, breathMinDistance = 100f, breathMaxDistance = 200f,
        )
        it.init(scene)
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

    private fun frames(seconds: Float) = repeat((seconds * 60f).toInt() + 1) { frame() }

    private fun sources(clip: String) = al.sources.values.filter { it.buffer == buffers.getValue(clip) }
    private fun playing(clip: String) = sources(clip).filter { it.isPlaying }

    private fun swimmer(at: Vector3f = Vector3f(1f, 1f, 1f)): GameObject =
        GameObject("Swimmer").addComponent(Transform(at)).also { scene.addChild(it) }

    @Test
    fun TheUnderwaterAmbience_PlaysOnlyWhileTheListenerIsUnderWater() {
        GameObject("Pool")
            .addComponent(Transform(Vector3f(0f, 2f, 0f)))
            .addComponent(WaterComponent(sizeX = 10f, sizeZ = 10f, depth = 3f).apply { waves.clear() })
            .also { scene.addChild(it) }
        camera.translation.set(1f, 4f, 1f)
        frames(0.3f)
        assertTrue(sources(ambience).isEmpty(), "above water")

        camera.translation.set(1f, 1f, 1f)
        frames(0.3f)
        val loop = playing(ambience).single()
        assertTrue(loop.looping)
        assertTrue(loop.gain > 0.5f, "faded in: ${loop.gain}")

        camera.translation.set(1f, 4f, 1f)
        frames(0.3f)
        assertTrue(sources(ambience).isEmpty(), "released once faded out on surfacing")
    }

    @Test
    fun OneStrokeSound_PerStrokeMarker_AtTheSwimmer() {
        val swimmer = swimmer(Vector3f(3f, 0f, -2f))
        frame()
        events.publish(AnimationEvent(swimmer, "swim_stroke", "swim_surface"))
        events.publish(AnimationEvent(swimmer, "swim_stroke", "swim_surface"))
        events.publish(AnimationEvent(swimmer, "jump", "swim_surface"))
        frame()
        val strokes = playing(stroke)
        assertEquals(2, strokes.size)
        strokes.forEach { assertEquals(Vector3f(3f, 0f, -2f), it.position) }

        al.sources.values.forEach { it.state = AL_STOPPED }
        frame()
        assertTrue(al.sources.isEmpty())
    }

    @Test
    fun TheGasp_OnlyWhenSurfacingAfterTheWarning() {
        val swimmer = swimmer()
        frame()
        events.publish(BreathChanged(swimmer, 0.6f, warning = false))
        events.publish(SwimSurfaced(swimmer))
        frame()
        assertTrue(sources(gasp).isEmpty(), "no warning, no gasp")

        events.publish(BreathChanged(swimmer, 0.25f, warning = true))
        frame()
        events.publish(BreathChanged(swimmer, 0.31f, warning = false)) // the refill can come before the surfacing
        events.publish(SwimSurfaced(swimmer))
        frame()
        assertEquals(1, playing(gasp).size)
    }

    @Test
    fun TheHeartbeat_LoopsOnTheSwimmerBelowTheWarning_AndStopsOnSurfacing() {
        val swimmer = swimmer(Vector3f(2f, -1f, 0f))
        frame()
        events.publish(BreathChanged(swimmer, 0.29f, warning = true))
        frame()
        val beat = playing(heartbeat).single()
        assertTrue(beat.looping)
        assertEquals(Vector3f(2f, -1f, 0f), beat.position)

        swimmer.getComponent<Transform>()!!.translation.set(4f, -1f, 0f)
        frame()
        assertEquals(Vector3f(4f, -1f, 0f), beat.position, "follows the swimmer")

        events.publish(SwimSurfaced(swimmer))
        frame()
        assertTrue(sources(heartbeat).isEmpty())
    }

    @Test
    fun Stop_ReleasesEverySwimSound() {
        val swimmer = swimmer()
        frame()
        events.publish(BreathChanged(swimmer, 0.2f, warning = true))
        events.publish(AnimationEvent(swimmer, "swim_stroke", "swim_under"))
        frame()
        assertEquals(2, al.sources.size)
        scene.isRunning = false
        frame()
        assertTrue(al.sources.isEmpty())
    }
}
