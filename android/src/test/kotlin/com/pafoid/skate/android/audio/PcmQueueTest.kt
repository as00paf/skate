package com.pafoid.skate.android.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ShortBuffer

class PcmQueueTest {
    @Test
    fun take_copiesWholeFrames_andKeepsTheRestForTheNextRead() {
        val queue = PcmQueue(channels = 2, mono = false)
        queue.refill(ShortBuffer.wrap(shortArrayOf(1, 2, 3, 4, 5, 6)))
        val out = ShortArray(5)
        assertEquals("two frames fit in five samples", 4, queue.take(out, 0))
        assertArrayEquals(shortArrayOf(1, 2, 3, 4, 0), out)
        assertFalse(queue.isEmpty)
        val next = ShortArray(4)
        assertEquals(2, queue.take(next, 1))
        assertArrayEquals(shortArrayOf(0, 5, 6, 0), next)
        assertTrue(queue.isEmpty)
    }

    @Test
    fun take_withMono_averagesTheChannels() {
        val queue = PcmQueue(channels = 2, mono = true)
        queue.refill(ShortBuffer.wrap(shortArrayOf(100, 300, -1000, 0, 32767, 32767)))
        assertEquals(1, queue.outChannels)
        val out = ShortArray(3)
        assertEquals(3, queue.take(out, 0))
        assertArrayEquals(shortArrayOf(200, -500, 32767), out)
    }

    @Test
    fun refill_readsFromTheBuffersPosition_andDropsAPartialFrame() {
        val queue = PcmQueue(channels = 2, mono = false)
        val source = ShortBuffer.wrap(shortArrayOf(9, 9, 1, 2, 3))
        source.position(2)
        queue.refill(source)
        val out = ShortArray(4)
        assertEquals(2, queue.take(out, 0))
        assertArrayEquals(shortArrayOf(1, 2, 0, 0), out)
        assertTrue(queue.isEmpty)
    }

    @Test
    fun clear_dropsWhatIsLeft() {
        val queue = PcmQueue(channels = 1, mono = false)
        queue.refill(ShortBuffer.wrap(shortArrayOf(1, 2, 3)))
        queue.clear()
        assertTrue(queue.isEmpty)
        assertEquals(0, queue.take(ShortArray(3), 0))
    }
}
