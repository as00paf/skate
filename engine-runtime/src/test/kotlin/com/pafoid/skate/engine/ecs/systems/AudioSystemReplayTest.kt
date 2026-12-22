package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.decode.AudioDecoder
import com.pafoid.skate.engine.assets.decode.DecodedAudio
import com.pafoid.skate.engine.assets.decode.PlatformDecoders
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.BufferInfo
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.audio.PcmStreamDecoder
import com.pafoid.skate.engine.audio.replay.AudioReplayFrame
import com.pafoid.skate.engine.audio.replay.RampDecoder
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.replay.ReplayBuffer
import com.pafoid.skate.engine.ecs.replay.ReplayPlayback
import com.pafoid.skate.engine.getComponent
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

/** AudioSystem records every voice it plays into its replay track, and plays the track in replay mode. */
class AudioSystemReplayTest {
    private val dir = createTempDirectory("aud38").toFile()
    private val clip = File(dir, "hum.wav").apply { writeBytes(ByteArray(1)) }.path
    private val al = FakeAudioBackend().apply { bufferInfo[7] = BufferInfo(44_100, 441_000) }
    private val logger = mockk<LoggerService>(relaxed = true)
    private val camera = Transform()
    private val cameraManager = mockk<CameraManager>(relaxed = true).also {
        every { it.camera } returns CameraComponent()
        every { it.transform } returns camera
    }
    private val assets = mockk<AssetsManager>(relaxed = true).also {
        every { it.getSound(any()) } answers { SoundBuffer(firstArg()).apply { bufferId = 7 } }
    }
    private val transforms = TransformSystem()
    private val scene = Scene("replay").apply { isRunning = true }
    private val system =
        AudioSystem(AudioEngine(logger, al.backend), logger, assets, cameraManager).also { it.init(scene) }
    private val opened = mutableListOf<String>()

    init {
        PlatformDecoders.audio = object : AudioDecoder {
            override val extensions = setOf("wav")
            override fun decode(path: String) = DecodedAudio(ByteArray(0), 1, 16, 44_100)
            override fun openStream(path: String, mono: Boolean): PcmStreamDecoder {
                opened += path
                return RampDecoder(1_000_000, sampleRate = 44_100)
            }
        }
    }

    @AfterEach
    fun tearDown() {
        PlatformDecoders.reset()
        dir.deleteRecursively()
    }

    private fun emitter(at: Vector3f): GameObject {
        val go = GameObject("emitter").addComponent(Transform(at))
            .addComponent(AudioComponent(clip, is3D = true, loops = true, volume = 0.8f))
        scene.addChild(go)
        return go
    }

    private fun frame(dt: Float = 1f / 30f) {
        scene.children.forEach { go -> go.getComponent<Transform>()?.let { transforms.updateTransform(it) } }
        transforms.updateTransform(camera)
        system.update(dt)
    }

    @Test
    fun capture_RecordsEachPlayingVoiceAsHeard() {
        val go = emitter(Vector3f(0f, 0f, -2f))
        frame()
        val source = al.playing.single()
        source.sampleOffset = 4410
        val out = AudioReplayFrame(8)
        val entities = mutableListOf<GameObject>()
        system.captureAudio(out) { entities += it; 5 }
        assertEquals(1, out.count)
        val v = out.voice(0)
        assertEquals(clip, v.clip)
        assertEquals(5, v.entity)
        assertEquals(listOf(go), entities)
        assertEquals(source.gain, v.gain)
        assertEquals(-2f, v.position.z, 1e-5f)
        assertTrue(v.looping)
        assertFalse(v.relative)
        assertEquals(0.1, v.offset, 1e-9)
        assertTrue(v.id > 0)
    }

    @Test
    fun aPausedVoice_IsNotRecorded_AndAReplayKeepsItsId() {
        val go = emitter(Vector3f(0f, 0f, -2f))
        frame()
        val out = AudioReplayFrame(8)
        system.captureAudio(out) { -1 }
        val id = out.voice(0).id
        checkNotNull(go.getComponent<AudioComponent>()).pause()
        frame()
        out.clear()
        system.captureAudio(out) { -1 }
        assertEquals(0, out.count)
        checkNotNull(go.getComponent<AudioComponent>()).play()
        frame()
        out.clear()
        system.captureAudio(out) { -1 }
        assertEquals(id, out.voice(0).id)
    }

    @Test
    fun replayMode_HoldsTheLiveVoices_PlaysTheRecording_AndResumesOnExit() {
        emitter(Vector3f(0f, 0f, -2f))
        val buffer = ReplayBuffer(64, listOf(system.replayTrack))
        repeat(10) {
            frame()
            buffer.record(scene, it / 30.0)
        }
        val live = al.playing.single()

        val playback = ReplayPlayback(buffer)
        scene.replay = playback
        playback.apply(scene)
        frame()
        assertFalse(live.isPlaying)
        assertEquals(listOf(clip), opened)
        val replayed = al.playing.single()
        assertEquals(live.gain, replayed.gain, 1e-6f)

        scene.replay = null
        frame()
        assertTrue(live.isPlaying)
        assertEquals(listOf(live), al.playing)
    }

    @Test
    fun aPausedReplay_PausesItsVoices_AndSlowMotionLowersThePitch() {
        emitter(Vector3f(0f, 0f, -2f))
        val buffer = ReplayBuffer(64, listOf(system.replayTrack))
        repeat(10) {
            frame()
            buffer.record(scene, it / 30.0)
        }
        val playback = ReplayPlayback(buffer)
        scene.replay = playback
        playback.speed = 0.5f
        playback.apply(scene)
        frame()
        val livePitch = al.sources.values.first().pitch
        val replayed = al.playing.single()
        assertEquals(livePitch * 0.5f, replayed.pitch, 1e-6f)
        playback.playing = false
        frame()
        assertTrue(al.playing.isEmpty())
    }

    private fun replayOf30Frames(): ReplayPlayback {
        emitter(Vector3f(0f, 0f, -2f))
        val buffer = ReplayBuffer(64, listOf(system.replayTrack))
        repeat(30) {
            frame()
            buffer.record(scene, it / 30.0)
        }
        return ReplayPlayback(buffer).also { scene.replay = it }
    }

    private fun play(playback: ReplayPlayback) {
        playback.advance(1f / 30f)
        playback.apply(scene)
        frame()
    }

    @Test
    fun scrubbingAPausedReplay_RestartsItsVoices_AndPauseAloneDoesNot() {
        val playback = replayOf30Frames()
        repeat(15) { play(playback) }
        playback.playing = false
        play(playback)
        playback.playing = true
        play(playback)
        assertEquals(1, opened.size)
        playback.playing = false
        playback.seek(0.0)
        play(playback)
        playback.playing = true
        play(playback)
        assertEquals(2, opened.size)
        assertEquals(1, al.playing.size)
    }

    @Test
    fun reverse_IsSilent_AndGoingForwardAgainRestartsTheVoices() {
        val playback = replayOf30Frames()
        repeat(15) { play(playback) }
        al.sources.values.forEach { al.playQueued(it.id) }
        playback.reverse = true
        play(playback)
        assertTrue(al.playing.isEmpty())
        playback.reverse = false
        play(playback)
        assertEquals(2, opened.size)
        assertEquals(1, al.playing.size)
    }

    @Test
    fun muteOutput_SilencesTheListenerUntilClosed() {
        frame()
        val hold = system.muteOutput()
        assertEquals(0f, al.listenerGain)
        hold.close()
        hold.close()
        assertEquals(1f, al.listenerGain)
    }
}
