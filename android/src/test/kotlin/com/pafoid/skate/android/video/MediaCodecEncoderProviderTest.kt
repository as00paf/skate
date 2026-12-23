package com.pafoid.skate.android.video

import com.pafoid.skate.engine.render.video.VideoEncoderProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.util.ServiceLoader

class MediaCodecEncoderProviderTest {
    @Test
    fun serviceLoader_findsTheAndroidEncoder() {
        val found = ServiceLoader.load(VideoEncoderProvider::class.java, javaClass.classLoader).toList()
        assertEquals(1, found.size)
        assertTrue(found.single() is MediaCodecEncoderProvider)
    }

    @Test
    fun anEncoderThatIsNotOpen_refusesFrames_andCancelDoesNothing() {
        val encoder = MediaCodecEncoder()
        assertEquals("mp4", encoder.fileExtension)
        assertThrows(IllegalStateException::class.java) { encoder.finish() }
        assertThrows(IllegalStateException::class.java) { encoder.writeFrame(ByteBuffer.allocate(4)) }
        encoder.cancel()
    }
}
