package com.pafoid.skate.engine.render.video

import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class VideoEncodersTest {
    @Test
    fun select_TakesTheFirstProviderThatWorks() {
        val encoder = mockk<VideoEncoder>()
        val unavailable = VideoEncoderProvider { null }
        val never = VideoEncoderProvider { error("asked after one that works") }
        assertSame(encoder, VideoEncoders.select(listOf(unavailable, VideoEncoderProvider { encoder }, never)))
        assertNull(VideoEncoders.select(listOf(unavailable)))
    }
}
