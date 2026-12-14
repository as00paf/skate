package com.pafoid.skate.android.audio

import com.pafoid.skate.engine.audio.PcmStreamDecoder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

class PcmStreamsTest {
    private class Ramp(override val channels: Int, private val samples: Int, private val perRead: Int) : PcmStreamDecoder {
        override val sampleRate = 22050
        private var next = 0
        override fun read(out: ShortArray): Int {
            val n = minOf(out.size, perRead, samples - next)
            for (i in 0 until n) out[i] = (next++ - 5000).toShort()
            return n
        }
        override fun rewind() { next = 0 }
        override fun close() {}
    }

    @Test
    fun readAll_concatenatesEveryRead_as16BitNativeOrder() {
        val audio = PcmStreams.readAll(Ramp(channels = 2, samples = 20_000, perRead = 3000), "a.ogg")
        assertEquals(2, audio.channels)
        assertEquals(16, audio.bitsPerSample)
        assertEquals(22050, audio.sampleRate)
        val shorts = ByteBuffer.wrap(audio.pcm).order(ByteOrder.nativeOrder()).asShortBuffer()
        assertEquals(20_000, shorts.remaining())
        assertArrayEquals(ShortArray(20_000) { (it - 5000).toShort() }, ShortArray(20_000).also { shorts.get(it) })
    }

    @Test
    fun readAll_refusesMoreThanTwoChannels() {
        assertThrows(IOException::class.java) { PcmStreams.readAll(Ramp(channels = 6, samples = 60, perRead = 60), "a.ogg") }
    }
}
