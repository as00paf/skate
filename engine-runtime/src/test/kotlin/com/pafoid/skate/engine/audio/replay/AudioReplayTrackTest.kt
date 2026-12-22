package com.pafoid.skate.engine.audio.replay

import com.pafoid.skate.engine.audio.ReverbParams
import com.pafoid.skate.engine.audio.ReverbPreset
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.replay.ReplayBuffer
import com.pafoid.skate.engine.ecs.replay.ReplayPlayback
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AudioReplayTrackTest {

    /** What the game plays: edited between recorded frames. */
    private class Live : AudioReplaySource {
        val voices = mutableListOf<ReplayVoice>()
        val listener = Vector3f()
        var forward = Vector3f(0f, 0f, -1f)
        var reverb: ReverbParams? = null
        var owner: GameObject? = null

        override fun captureAudio(frame: AudioReplayFrame, entityIndex: (GameObject) -> Int) {
            frame.listenerPosition.set(listener)
            frame.listenerForward.set(forward)
            frame.reverb = reverb
            voices.forEach { v ->
                val slot = frame.add() ?: return
                slot.set(v)
                owner?.let { if (v.id == 1) slot.entity = entityIndex(it) }
            }
        }
    }

    private fun voice(id: Int, clip: String, offset: Double, gain: Float = 1f, x: Float = 0f) = ReplayVoice().apply {
        this.id = id
        this.clip = clip
        this.offset = offset
        this.gain = gain
        position.set(x, 0f, 0f)
    }

    private fun heard(id: Int): ReplayVoice = checkNotNull(track.current.find(id)) { "voice $id is not heard" }

    private val scene = Scene("replay-audio")
    private val live = Live()
    private val track = AudioReplayTrack(live, maxVoices = 4)
    private val buffer = ReplayBuffer(8, listOf(track))

    /** Frame 0 at 0 s: voice 1. Frame 1 at 0.1 s: voice 1 moved and louder, voice 2 0.04 s in. Frame 2: none. */
    private fun recordThreeFrames() {
        live.voices += voice(1, "a.ogg", 0.0, gain = 0.5f)
        buffer.record(scene, 0.0)
        live.voices.clear()
        live.voices += voice(1, "a.ogg", 0.1, gain = 1f, x = 10f)
        live.voices += voice(2, "b.wav", 0.04)
        live.listener.set(4f, 0f, 0f)
        buffer.record(scene, 0.1)
        live.voices.clear()
        buffer.record(scene, 0.2)
    }

    @Test
    fun betweenTwoFrames_ParametersAndOffsetAreInterpolated() {
        recordThreeFrames()
        assertTrue(track.applyAt(buffer, 0.05))
        val v = heard(1)
        assertEquals("a.ogg", v.clip)
        assertEquals(0.75f, v.gain, 1e-5f)
        assertEquals(5f, v.position.x, 1e-5f)
        assertEquals(0.05, v.offset, 1e-9)
        assertEquals(2f, track.current.listenerPosition.x, 1e-5f)
    }

    @Test
    fun aVoiceStartedBetweenFrames_IsHeardFromItsRealStart() {
        recordThreeFrames()
        track.applyAt(buffer, 0.05)
        assertNull(track.current.find(2))
        track.applyAt(buffer, 0.08)
        assertEquals(0.02, heard(2).offset, 1e-9)
    }

    @Test
    fun aVoiceGoneFromTheNextFrame_PlaysUntilThatFrame() {
        recordThreeFrames()
        track.applyAt(buffer, 0.15)
        assertEquals(0.15, heard(1).offset, 1e-9)
        assertEquals(0.09, heard(2).offset, 1e-9)
        track.applyAt(buffer, 0.2)
        assertEquals(0, track.current.count)
    }

    @Test
    fun inReplayMode_ApplyUsesThePlaybackTimes() {
        recordThreeFrames()
        val playback = ReplayPlayback(buffer)
        scene.replay = playback
        playback.seek(0.08)
        playback.apply(scene)
        assertEquals(0.02, heard(2).offset, 1e-6)
        assertEquals(0.08, heard(1).offset, 1e-6)
    }

    @Test
    fun clipEntityFlagsAndReverb_SurviveTheRecording() {
        val owner = GameObject("radio")
        live.owner = owner
        live.reverb = ReverbPreset.CAVE.params
        live.forward = Vector3f(1f, 0f, 0f)
        live.voices += voice(1, "music/theme.ogg", 42.5).apply {
            looping = true
            relative = true
            lowPass = 0.3f
            send = 0.6f
            pitch = 1.2f
        }
        buffer.record(scene, 0.0)
        track.applyAt(buffer, 0.0)
        val v = heard(1)
        assertEquals("music/theme.ogg", v.clip)
        assertEquals(buffer.entities.find(owner.guid), v.entity)
        assertTrue(v.entity >= 0)
        assertTrue(v.looping && v.relative)
        assertEquals(0.3f, v.lowPass)
        assertEquals(0.6f, v.send)
        assertEquals(1.2f, v.pitch)
        assertEquals(42.5, v.offset, 1e-9)
        assertEquals(ReverbPreset.CAVE.params, track.current.reverb)
        assertEquals(1f, track.current.listenerForward.x, 1e-6f)
    }

    @Test
    fun moreVoicesThanSlots_KeepsTheFirstOnes() {
        repeat(6) { live.voices += voice(it + 1, "c$it.wav", 0.0) }
        buffer.record(scene, 0.0)
        track.applyAt(buffer, 0.0)
        assertEquals(4, track.current.count)
        assertNotNull(track.current.find(4))
        assertNull(track.current.find(5))
    }

    @Test
    fun recording_NeverGrowsTheStorage() {
        val bytes = track.memoryBytes
        assertTrue(bytes > 0)
        live.voices += voice(1, "a.ogg", 0.0)
        repeat(50) { buffer.record(scene, it / 30.0) }
        assertEquals(bytes, track.memoryBytes)
    }

    @Test
    fun afterTheRingWraps_TheNewestFramesAreRead() {
        repeat(20) { i ->
            live.voices.clear()
            live.voices += voice(i + 1, "v$i.wav", 0.0, gain = i / 20f)
            buffer.record(scene, i * 0.1)
        }
        track.applyAt(buffer, buffer.endTime)
        assertEquals(20, track.current.voice(0).id)
        assertEquals("v19.wav", track.current.voice(0).clip)
        track.applyAt(buffer, buffer.startTime)
        assertEquals(13, track.current.voice(0).id)
    }

    @Test
    fun clear_ForgetsTheFrames() {
        recordThreeFrames()
        buffer.clear()
        assertTrue(!track.applyAt(buffer, 0.0))
        live.voices.clear()
        buffer.record(scene, 0.0)
        track.applyAt(buffer, 0.0)
        assertEquals(0, track.current.count)
    }
}
