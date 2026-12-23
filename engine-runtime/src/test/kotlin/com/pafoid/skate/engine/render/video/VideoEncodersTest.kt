package com.pafoid.skate.engine.render.video

import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class VideoEncodersTest {
    @Test
    fun select_TakesTheFirstProviderThatWorks() {
        val encoder = encoder("mp4")
        val unavailable = VideoEncoderProvider { null }
        val never = VideoEncoderProvider { error("asked after one that works") }
        val providers = listOf(unavailable, VideoEncoderProvider { encoder }, never)
        assertSame(encoder, VideoEncoders.select(null, providers, jpeg))
        assertTrue(VideoEncoders.select(null, listOf(unavailable), jpeg) is MjpegAviEncoder)
        assertNull(VideoEncoders.select(null, listOf(unavailable), null))
    }

    @Test
    fun select_ByExtension_GivesOnlyAnEncoderThatWritesIt() {
        val encoder = encoder("mp4")
        val works = listOf(VideoEncoderProvider { encoder })
        assertSame(encoder, VideoEncoders.select("mp4", works, jpeg))
        assertNull(VideoEncoders.select("webm", works, jpeg))
        assertNull(VideoEncoders.select("mp4", emptyList(), jpeg))
        val notAsked = listOf(VideoEncoderProvider { error("asked for an AVI") })
        assertTrue(VideoEncoders.select("avi", notAsked, jpeg) is MjpegAviEncoder)
        assertNull(VideoEncoders.select("avi", works, null))
    }

    @Test
    fun estimatedBytes_FollowsTheBitRate_AndMotionJpegsMeasuredSize() {
        val minute = 60 * VideoPreset.SHARE.fps
        assertEquals(12_192_000L / 8 * 60, VideoPreset.SHARE.bytesAtBitRate(minute))
        val motionJpeg = MjpegAviEncoder(jpeg).estimatedBytes(VideoPreset.SHARE, minute) / 60
        assertTrue(motionJpeg in 9_000_000..9_500_000, "$motionJpeg bytes a second")
    }

    private val jpeg = JpegEncoder { _, _, _, _ -> ByteArray(4) }

    private fun encoder(extension: String) = mockk<VideoEncoder> { every { fileExtension } returns extension }
}
