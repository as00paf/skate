package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.decode.AudioDecoder
import com.pafoid.skate.engine.assets.decode.DecodedAudio
import com.pafoid.skate.engine.assets.decode.PlatformDecoders
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.BufferInfo
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.audio.PcmStreamDecoder
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.SceneAction
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.io.IOException
import kotlin.io.path.createTempDirectory

class AudioPauseAndScenesTest {

    private class Song : PcmStreamDecoder {
        override val channels = 2
        override val sampleRate = RATE
        var soughtTo = -1L
        override fun read(out: ShortArray) = out.size
        override fun rewind() = Unit
        override fun seek(frame: Long) = true.also { soughtTo = frame }
        var closed = false
        override fun close() { closed = true }
    }

    private val events = EventSystem(mockk(relaxed = true))
    private var inPlay = true
    private val songs = mutableListOf<Song>()
    private val al = FakeAudioBackend()
    private val dir = createTempDirectory("aud44").toFile()
    private val theme = clip("theme.ogg")
    private val engineHum = clip("hum.wav")
    private val assets = mockk<AssetsManager>(relaxed = true).also {
        every { it.getSound(any()) } answers { SoundBuffer(firstArg()).apply { bufferId = BUFFER } }
    }
    private val cameras = mockk<CameraManager>(relaxed = true).also {
        every { it.camera } returns CameraComponent()
        every { it.transform } returns Transform()
    }
    private val system: AudioSystem

    init {
        PlatformDecoders.audio = object : AudioDecoder {
            override val extensions = setOf("ogg", "wav")
            override fun decode(path: String): DecodedAudio = throw IOException("not used")
            override fun openStream(path: String, mono: Boolean) = Song().also { songs += it }
        }
        al.bufferInfo[BUFFER] = BufferInfo(RATE, RATE * 10L)
        val engine = AudioEngine(mockk(relaxed = true), al.backend)
        system = AudioSystem(engine, mockk(relaxed = true), assets, cameras, eventSystem = events)
    }

    @AfterEach
    fun tearDown() {
        PlatformDecoders.reset()
        dir.deleteRecursively()
    }

    private fun clip(name: String) = File(dir, name).apply { writeBytes(ByteArray(1)) }.path

    private fun music(playOnAwake: Boolean = true, kept: Boolean = false) =
        AudioComponent(
            theme, is3D = false, loops = true, bus = BusId.MUSIC, playOnAwake = playOnAwake, keepAcrossScenes = kept,
        )

    private fun scene(vararg sources: AudioComponent) = Scene("s").apply {
        isRunning = true
        sources.forEach { addChild(GameObject("source").addComponent(Transform()).addComponent(it)) }
    }

    private fun frames(seconds: Float) = repeat((seconds * 60).toInt()) { system.update(1f / 60f) }

    private fun play(scene: Scene) {
        system.init(scene)
        frames(0.1f)
    }

    @Test
    fun Pause_MusicGoesOnLowered_EffectsStopAndResumeWhereTheyWere() {
        val scene = scene(music(), AudioComponent(engineHum, is3D = false, loops = true))
        play(scene)
        val (song, hum) = al.playing
        hum.sampleOffset = 500
        val full = song.gain

        scene.isPaused = true
        frames(1f)
        assertTrue(song.isPlaying)
        assertEquals(full * 0.5f, song.gain, 1e-4f)
        assertFalse(hum.isPlaying)

        scene.isPaused = false
        frames(1f)
        assertEquals(full, song.gain, 1e-4f)
        assertEquals(listOf(song, hum), al.playing)
        assertEquals(500, hum.sampleOffset)
    }

    @Test
    fun Pitch_IsHeardWhileTheSoundPlays() {
        val hum = AudioComponent(engineHum, is3D = false, loops = true)
        play(scene(hum))
        hum.applyPitch(1.5f)
        frames(0.1f)
        assertEquals(1.5f, al.playing.single().pitch)
    }

    @Test
    fun Pause_MusicStartsAndFadesInThePause_AnEffectWaits() {
        val song = music(playOnAwake = false).apply { volume = 0f }
        val effect = AudioComponent(engineHum, is3D = false, playOnAwake = false)
        val scene = scene(song, effect)
        play(scene)
        scene.isPaused = true
        song.play()
        song.fadeTo(1f, 1f)
        effect.play()
        frames(0.5f)
        assertTrue(song.isPlaying)
        assertEquals(0.5f, song.volume, 0.02f)
        assertEquals(1, al.playing.size)

        scene.isPaused = false
        frames(0.1f)
        assertEquals(2, al.playing.size)
    }

    @Test
    fun SceneLoad_TheSameSongGoesOnAtItsPlaceAndVolume() {
        play(scene(music(kept = true)))
        val source = al.playing.single()
        source.sampleOffset = RATE * 3
        val gain = source.gain

        val next = music(playOnAwake = false, kept = true).apply { volume = 0.25f }
        val scene = scene(next).apply { isRunning = false }
        system.gameInPlay = { true }
        system.init(scene)
        assertEquals(3f, next.playbackPosition, 1e-3f, "a script can tell before play()")
        system.update(1f / 60f)
        scene.isRunning = true
        scene.isPaused = true
        frames(2f)
        assertEquals(gain, source.gain, 1e-4f, "the loading screen must not lower it")

        scene.isPaused = false
        next.play()
        frames(3f)
        assertSame(source, al.playing.single())
        assertEquals(1, songs.size, "the song was opened again")
        assertEquals(gain * 0.25f, source.gain, 1e-4f)
        assertTrue(next.isPlaying)
    }

    @Test
    fun SceneLoad_AKeptSongNobodyTakesOverFadesOut() {
        play(scene(music(kept = true)))
        system.init(scene(music(playOnAwake = false, kept = true)))
        frames(1f)
        assertTrue(al.playing.single().gain in 0.1f..0.9f)
        frames(1f)
        assertTrue(al.sources.isEmpty())
    }

    @Test
    fun SceneLoad_StopReleasesAKeptSong() {
        system.gameInPlay = { inPlay }
        play(scene(music(kept = true)))
        inPlay = false
        system.init(scene(music(kept = true)).apply { isRunning = false })
        assertTrue(al.sources.isEmpty(), "must not wait for a frame")
        assertTrue(songs.single().closed, "its file stays open")
    }

    @Test
    fun SceneClosed_OutsidePlay_LetsGoOfEveryVoice_InPlayTheNextSceneDecides() {
        system.gameInPlay = { inPlay }
        val scene = scene(music(kept = true))
        play(scene)
        events.publish(SceneAction.Closed(scene))
        assertEquals(1, al.playing.size)
        inPlay = false
        events.publish(SceneAction.Closed(scene))
        assertTrue(al.sources.isEmpty() && songs.single().closed)
    }

    @Test
    fun Position_StartsThere_ForStreamsAndLoadedSounds() {
        val song = music(playOnAwake = false)
        val hum = AudioComponent(engineHum, is3D = false, loops = true, playOnAwake = false)
        play(scene(song, hum))
        song.playbackPosition = 20f
        hum.playbackPosition = 12f
        song.play()
        hum.play()
        frames(0.1f)
        assertEquals(RATE * 20L, songs.single().soughtTo)
        assertEquals(20f, song.playbackPosition, 1e-3f)
        assertEquals(2f, hum.playbackPosition, 1e-3f, "wraps round the 10 s loop")
    }

    private companion object {
        const val RATE = 48000
        const val BUFFER = 7
    }
}
