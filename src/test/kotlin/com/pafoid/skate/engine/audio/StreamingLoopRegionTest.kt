package com.pafoid.skate.engine.audio

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** AUD-14: a looping stream plays its intro once, then repeats the loop region. */
class StreamingLoopRegionTest {

    /** Mono, [frames] long; each sample holds its frame index, so the uploads show what was played. */
    private class IndexDecoder(private val frames: Int) : PcmStreamDecoder {
        override val channels = 1
        override val sampleRate = 100
        private var position = 0
        var rewinds = 0
        override fun read(out: ShortArray): Int {
            val n = minOf(out.size, frames - position)
            for (i in 0 until n) out[i] = (position + i).toShort()
            position += n
            return n
        }
        override fun rewind() {
            rewinds++
            position = 0
        }
        override fun close() {}
    }

    /** Plays every queued buffer at once and records the samples, in order. */
    private class RecordingSink : StreamSink {
        val played = mutableListOf<Short>()
        private val queued = ArrayDeque<Int>()
        override fun createBuffers(count: Int) = IntArray(count) { it + 1 }
        override fun deleteBuffers(ids: IntArray) {}
        override fun upload(bufferId: Int, pcm: ShortArray, sampleCount: Int, channels: Int, sampleRate: Int) {
            for (i in 0 until sampleCount) played += pcm[i]
        }
        override fun queue(bufferId: Int) { queued.addLast(bufferId) }
        override fun unqueueProcessed(): IntArray = queued.toIntArray().also { queued.clear() }
        override fun queuedCount() = queued.size
        override fun isStopped() = false
        override fun play() {}
    }

    private fun play(region: LoopFrames?, looping: Boolean, frames: Int = 10, updates: Int = 10): List<Short> {
        val sink = RecordingSink()
        val player = StreamingPlayer(IndexDecoder(frames), sink, looping, bufferCount = 2, chunkSamples = 4, loopRegion = region)
        player.start()
        repeat(updates) { player.update() }
        return sink.played
    }

    @Test
    fun `a looping stream plays the intro once then repeats the region`() {
        val played = play(LoopFrames(start = 3, end = 7), looping = true)
        val expected = listOf<Short>(0, 1, 2, 3, 4, 5, 6) + List(5) { listOf<Short>(3, 4, 5, 6) }.flatten()
        assertEquals(expected, played.take(expected.size))
    }

    @Test
    fun `a region ending at the end of the stream repeats from its start`() {
        val played = play(LoopFrames(start = 8, end = Long.MAX_VALUE), looping = true)
        assertEquals(listOf<Short>(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 8, 9, 8, 9), played.take(14))
    }

    @Test
    fun `without looping the region is ignored and the stream plays to its end`() {
        assertEquals((0 until 10).map { it.toShort() }, play(LoopFrames(3, 7), looping = false))
    }

    @Test
    fun `a region starting past the end of the stream loops the whole stream`() {
        val played = play(LoopFrames(start = 50, end = Long.MAX_VALUE), looping = true, frames = 6)
        assertEquals(listOf<Short>(0, 1, 2, 3, 4, 5, 0, 1, 2, 3, 4, 5), played.take(12))
        assertTrue(played.size > 12)
    }

    @Test
    fun `a looping stream without a region plays to its full end before restarting`() {
        val played = play(null, looping = true, frames = 10)
        assertEquals(listOf<Short>(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 0, 1, 2, 3, 4), played.take(15))
    }
}
