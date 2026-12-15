package com.pafoid.skate.android.audio

import com.pafoid.skate.engine.audio.PcmStreamDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class ReadAheadPcmStreamTest {
    /** Sample i is i (mod 32768); records the thread that reads it. */
    private class Ramp(
        private val samples: Int,
        override val channels: Int = 2,
        private val failAt: Int = -1,
        private val delayMs: Long = 0,
    ) : PcmStreamDecoder {
        override val sampleRate = 22050
        var next = 0
        val closed = AtomicBoolean()
        val rewinds = AtomicInteger()
        @Volatile var readThread: Thread? = null

        override fun read(out: ShortArray): Int {
            readThread = Thread.currentThread()
            if (delayMs > 0) Thread.sleep(delayMs)
            if (failAt in next until next + out.size) throw IOException("bad page")
            val n = minOf(out.size, samples - next)
            for (i in 0 until n) out[i] = (next++ % 32768).toShort()
            return n
        }

        override fun rewind() {
            rewinds.incrementAndGet()
            next = 0
        }

        override fun close() = closed.set(true)
    }

    private fun readAll(stream: PcmStreamDecoder, chunk: Int = 1000): List<Short> {
        val out = ShortArray(chunk)
        val all = ArrayList<Short>()
        while (true) {
            val n = stream.read(out)
            if (n == 0) return all
            for (i in 0 until n) all += out[i]
        }
    }

    @Test
    fun readsTheSourcesSamplesInOrder_throughARingSmallerThanTheStream_andEndsWithZero() {
        val source = Ramp(samples = 100_000)
        ReadAheadPcmStream(source, capacitySamples = 20_000).use { stream ->
            val all = readAll(stream, chunk = 3000)

            assertEquals(100_000, all.size)
            assertTrue(all.withIndex().all { (i, s) -> s == (i % 32768).toShort() })
            assertEquals(0, stream.read(ShortArray(10)))
        }
    }

    @Test
    fun theSourceIsReadOnTheDecoderThread_notTheCallers() {
        val source = Ramp(samples = 10_000)
        ReadAheadPcmStream(source).use { stream ->
            stream.read(ShortArray(100))

            assertNotEquals(Thread.currentThread(), source.readThread)
        }
    }

    @Test
    fun aFullReadReturnsEveryRequestedSample_evenFromASlowSource() {
        val source = Ramp(samples = 50_000, delayMs = 5)
        ReadAheadPcmStream(source, capacitySamples = 16_384).use { stream ->
            assertEquals(30_000, stream.read(ShortArray(30_000)))
        }
    }

    @Test
    fun rewind_restartsFromTheFirstSample_andDropsWhatWasDecodedAhead() {
        val source = Ramp(samples = 60_000)
        ReadAheadPcmStream(source, capacitySamples = 20_000).use { stream ->
            val out = ShortArray(5000)
            stream.read(out)
            stream.read(out)
            assertEquals(5000.toShort(), out[0])

            stream.rewind()

            assertEquals(5000, stream.read(out))
            assertEquals(0.toShort(), out[0])
            assertEquals(4999.toShort(), out[4999])
            assertEquals(60_000, 5000 + readAll(stream).size)
        }
        assertTrue(source.rewinds.get() >= 1)
    }

    @Test
    fun rewindAfterTheEnd_playsTheStreamAgain() {
        val source = Ramp(samples = 9000)
        ReadAheadPcmStream(source).use { stream ->
            assertEquals(9000, readAll(stream).size)

            stream.rewind()

            assertEquals(9000, readAll(stream).size)
        }
    }

    @Test
    fun aDecodeFailure_reachesTheReader_asAnIOException() {
        val source = Ramp(samples = 100_000, failAt = 40_000)
        ReadAheadPcmStream(source).use { stream ->
            val error = assertThrows(IOException::class.java) { readAll(stream) }

            assertTrue(error.message, error.message!!.contains("bad page"))
        }
    }

    @Test
    fun close_stopsTheDecoder_andClosesTheSourceOnItsThread() {
        val source = Ramp(samples = Int.MAX_VALUE)
        val stream = ReadAheadPcmStream(source, capacitySamples = 16_384)
        stream.read(ShortArray(100))

        stream.close()
        stream.close()

        assertTrue("the source is closed", source.closed.get())
        assertThrows(IllegalStateException::class.java) { stream.read(ShortArray(1)) }
    }
}
