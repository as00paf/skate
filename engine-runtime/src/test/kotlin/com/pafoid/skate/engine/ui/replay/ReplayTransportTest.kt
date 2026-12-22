package com.pafoid.skate.engine.ui.replay

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReplayTransportTest {
    private val playback = recording(seconds = 10.0, from = 5.0)
    private val transport = ReplayTransport(playback)

    @Test
    fun Transport_TimesStartAtZero_AndTheClipIsTheWholeRecording() {
        assertEquals(10.0, transport.duration, 1e-6)
        assertEquals(0.0, transport.position, 1e-6)
        assertEquals(0.0 to transport.duration, transport.clipStart to transport.clipEnd)
    }

    @Test
    fun Transport_PlayingStopsAtTheClipsEnd_AndPlayStartsTheClipAgain() {
        transport.scrub(2.0)
        transport.markStart()
        transport.scrub(4.0)
        transport.markEnd()
        transport.scrub(3.0)
        transport.togglePlaying()
        playback.advance(5f)
        assertEquals(4.0, transport.position, 1e-6)
        assertFalse(playback.playing)

        transport.togglePlaying()
        assertEquals(2.0, transport.position, 1e-6)
        assertTrue(playback.playing)
    }

    @Test
    fun Transport_ScrubbingReachesTheRecordingOutsideTheClip_AndPlaysOnFromThere() {
        transport.scrub(4.0)
        transport.markEnd()
        transport.scrub(7.0)
        assertEquals(7.0, transport.position, 1e-6)
        assertFalse(playback.playing)
        transport.togglePlaying()
        playback.advance(20f)
        assertEquals(10.0, transport.position, 1e-6)
    }

    @Test
    fun Transport_MarksNeverCross_AndTheClipIsNeverEmpty() {
        transport.scrub(6.0)
        transport.markEnd()
        transport.scrub(8.0)
        transport.markStart()
        assertEquals(8.0 to 10.0, transport.clipStart to transport.clipEnd)

        transport.scrub(3.0)
        transport.markEnd()
        assertEquals(0.0 to 3.0, transport.clipStart to transport.clipEnd)

        transport.scrub(0.0)
        transport.markEnd()
        assertEquals(ReplayTransport.MIN_CLIP_SECONDS, transport.clipSeconds, 1e-6)

        transport.clearMarks()
        transport.scrub(10.0)
        transport.markStart()
        assertEquals(ReplayTransport.MIN_CLIP_SECONDS, transport.clipSeconds, 1e-6)
    }

    @Test
    fun Transport_SpeedsWrapAround() {
        transport.nextSpeed()
        assertEquals(2f, playback.speed)
        transport.nextSpeed()
        assertEquals(0.25f, playback.speed)
    }
}
