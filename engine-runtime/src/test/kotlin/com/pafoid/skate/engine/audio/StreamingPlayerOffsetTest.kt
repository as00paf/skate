package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.audio.replay.RampDecoder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A stream started mid-way (a replay voice) and the position a replay records (the music's stream position). */
class StreamingPlayerOffsetTest {

    /** Keeps the first sample and the length of every upload, in queue order. */
    private class RecordingSink : StreamSink {
        val firstSamples = mutableListOf<Int>()
        val lengths = mutableListOf<Int>()
        val queued = ArrayDeque<Int>()
        val processed = ArrayDeque<Int>()
        override fun createBuffers(count: Int) = IntArray(count) { it + 1 }
        override fun deleteBuffers(ids: IntArray) = Unit
        override fun upload(bufferId: Int, pcm: ShortArray, sampleCount: Int, channels: Int, sampleRate: Int) {
            firstSamples += pcm[0].toInt()
            lengths += sampleCount / channels
        }
        override fun queue(bufferId: Int) { queued.addLast(bufferId) }
        override fun unqueueProcessed(): IntArray {
            val ids = processed.toIntArray()
            processed.clear()
            ids.forEach { queued.remove(it) }
            return ids
        }
        override fun queuedCount() = queued.size
        override fun isStopped() = false
        override fun play() = Unit
        fun consumeFirst() { processed.addLast(queued.first()) }
    }

    @Test
    fun start_FromAFrame_PlaysFromExactlyThatFrame() {
        val sink = RecordingSink()
        val player = StreamingPlayer(RampDecoder(10_000), sink, bufferCount = 3, chunkSamples = 1000)
        player.start(fromFrame = 1234)
        assertEquals(listOf(1234, 2000, 3000), sink.firstSamples)
        assertEquals(766, sink.lengths[0])
        assertEquals(1234L, player.playedFrame(0))
        assertEquals(1300L, player.playedFrame(66))
    }

    @Test
    fun playedFrame_FollowsTheQueueAsBuffersAreUsed() {
        val sink = RecordingSink()
        val player = StreamingPlayer(RampDecoder(10_000), sink, bufferCount = 3, chunkSamples = 1000)
        player.start()
        assertEquals(0L, player.playedFrame(0))
        assertEquals(250L, player.playedFrame(250))
        sink.consumeFirst()
        player.update()
        assertEquals(1010L, player.playedFrame(10))
    }

    @Test
    fun start_PastTheEndOfALoopingStream_WrapsAround() {
        val sink = RecordingSink()
        val player = StreamingPlayer(RampDecoder(1000), sink, looping = true, bufferCount = 2, chunkSamples = 400)
        player.start(fromFrame = 2500)
        assertEquals(500, sink.firstSamples[0])
        assertEquals(500L, player.playedFrame(0))
    }

    @Test
    fun start_PastTheEndOfALoopRegion_WrapsInsideTheRegion() {
        val sink = RecordingSink()
        val region = LoopFrames(200, 600)
        val player = StreamingPlayer(RampDecoder(1000), sink, looping = true, chunkSamples = 100, loopRegion = region)
        player.start(fromFrame = 850)
        assertEquals(450, sink.firstSamples[0])
    }

    @Test
    fun start_PastTheEndOfAOneShot_HasNothingToPlay() {
        val sink = RecordingSink()
        val player = StreamingPlayer(RampDecoder(1000), sink, chunkSamples = 400)
        player.start(fromFrame = 5000)
        assertTrue(sink.firstSamples.isEmpty())
        assertTrue(player.isFinished)
    }
}
