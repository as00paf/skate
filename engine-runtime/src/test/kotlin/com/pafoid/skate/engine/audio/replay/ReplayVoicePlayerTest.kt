package com.pafoid.skate.engine.audio.replay

import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.audio.SoundImportSettings
import com.pafoid.skate.engine.core.LoggerService
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.IOException

class ReplayVoicePlayerTest {
    private val al = FakeAudioBackend()
    private val logger = mockk<LoggerService>(relaxed = true)
    private val engine = AudioEngine(logger, al.backend)
    private val opened = mutableListOf<Pair<String, RampDecoder>>()
    private var frames = 100_000
    private val player = ReplayVoicePlayer(
        engine, logger,
        decoders = { path, mono ->
            if (path == "broken.ogg") throw IOException("bad file")
            RampDecoder(frames, channels = if (mono) 1 else 2).also { opened += path to it }
        },
        soundSettings = { SoundImportSettings() },
    )
    private val frame = AudioReplayFrame(8)

    @BeforeEach
    fun setUp() {
        assertTrue(engine.init())
    }

    private fun add(
        id: Int,
        clip: String = "a.ogg",
        offset: Double = 0.0,
        gain: Float = 0.5f,
    ) = checkNotNull(frame.add()).apply {
        this.id = id
        this.clip = clip
        this.offset = offset
        this.gain = gain
        pitch = 1f
        relative = false
        position.set(id.toFloat(), 0f, 0f)
    }

    @Test
    fun aNewVoice_StartsWithItsRecordedParametersAndOffset() {
        add(1, offset = 2.0, gain = 0.4f).pitch = 1.5f
        frame.listenerPosition.set(3f, 0f, 0f)
        player.sync(frame)
        val source = al.playing.single()
        assertEquals(0.4f, source.gain)
        assertEquals(1.5f, source.pitch)
        assertEquals(1f, source.position.x)
        assertEquals(3f, al.listenerPosition.x)
        val decoder = opened.single().second
        assertTrue(decoder.position > 2000)
        assertEquals(1, player.activeCount)
    }

    @Test
    fun positionalVoices_DecodeMono_RelativeOnesKeepTheirChannels() {
        add(1, clip = "step.wav")
        add(2, clip = "music.ogg").relative = true
        player.sync(frame)
        assertEquals(listOf("step.wav", "music.ogg"), opened.map { it.first })
        assertEquals(1, opened[0].second.channels)
        assertEquals(2, opened[1].second.channels)
    }

    @Test
    fun aVoiceGoneFromTheFrame_Stops() {
        add(1)
        add(2)
        player.sync(frame)
        assertEquals(2, al.playing.size)
        frame.clear()
        add(2)
        player.sync(frame)
        assertEquals(1, al.playing.size)
        assertEquals(1, player.activeCount)
        assertTrue(opened[0].second.closed)
    }

    @Test
    fun parameters_FollowEveryFrame_AndSpeedScalesThePitch() {
        val v = add(1)
        player.sync(frame)
        v.gain = 0.9f
        v.position.set(7f, 0f, 0f)
        player.sync(frame, speed = 0.5f)
        val source = al.playing.single()
        assertEquals(0.9f, source.gain)
        assertEquals(7f, source.position.x)
        assertEquals(0.5f, source.pitch)
        assertEquals(1, opened.size)
    }

    @Test
    fun restart_StartsEveryVoiceAgainFromItsOffset() {
        add(1)
        player.sync(frame)
        player.sync(frame, restart = true)
        assertEquals(2, opened.size)
        assertTrue(opened[0].second.closed)
        assertEquals(1, al.playing.size)
    }

    @Test
    fun aVoiceThatEnded_IsNotStartedAgainUntilARestart() {
        frames = 10
        add(1)
        player.sync(frame)
        al.sources.values.forEach { s -> s.processed.addAll(s.queued); s.queued.clear() }
        player.sync(frame)
        assertEquals(0, player.activeCount)
        player.sync(frame)
        assertEquals(1, opened.size)
        player.sync(frame, restart = true)
        assertEquals(2, opened.size)
    }

    @Test
    fun pause_HoldsTheVoices_AndTheNextSyncResumesThem() {
        add(1)
        player.sync(frame)
        player.pause()
        assertEquals(0, al.playing.size)
        player.sync(frame)
        assertEquals(1, al.playing.size)
        assertEquals(1, opened.size)
    }

    @Test
    fun aClipThatFailsToDecode_IsSkippedAndLoggedOnce() {
        add(1, clip = "broken.ogg")
        player.sync(frame)
        player.sync(frame, restart = true)
        assertEquals(0, player.activeCount)
        assertTrue(al.sources.isEmpty())
        verify(exactly = 1) { logger.log(match { it.contains("broken.ogg") }, any(), any()) }
    }

    @Test
    fun close_ReleasesEverySource() {
        add(1)
        add(2)
        player.sync(frame)
        player.close()
        assertTrue(al.sources.isEmpty())
    }
}
