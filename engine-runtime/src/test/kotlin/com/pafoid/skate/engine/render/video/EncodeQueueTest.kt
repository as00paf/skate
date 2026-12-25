package com.pafoid.skate.engine.render.video

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.Semaphore

class EncodeQueueTest {
    private open class Recorder : VideoEncoder {
        val calls = ArrayList<String>()
        val frames = ArrayList<List<Int>>()
        val threads = HashSet<Thread>()
        override val fileExtension = "fake"
        private fun note(call: String) {
            calls += call
            threads += Thread.currentThread()
        }
        override fun open(spec: VideoSpec) = note("open")
        override fun writeFrame(frame: ByteBuffer) {
            note("frame")
            frames += List(frame.remaining()) { frame.get(it).toInt() and 0xFF }
        }
        override fun finish() = note("finish")
        override fun cancel() = note("cancel")
    }

    private val spec = VideoSpec(2, 2, 30, File("unused"))

    private fun frame(first: Int): (ByteBuffer) -> Unit = { out -> repeat(16) { out.put(it, (first + it).toByte()) } }

    @Test
    fun Frames_ReachTheEncoderInOrder_TopRowFirst_Opaque_OnOneOtherThread() {
        val encoder = Recorder()
        val queue = EncodeQueue(encoder, spec)
        repeat(8) { queue.write(frame(it * 16)) }
        queue.finish()

        assertEquals(listOf("open") + List(8) { "frame" } + "finish", encoder.calls)
        for ((n, pixels) in encoder.frames.withIndex()) {
            val source = List(16) { if (it % 4 == 3) 255 else n * 16 + it }
            assertEquals(source.drop(8) + source.take(8), pixels, "frame $n")
        }
        assertTrue(encoder.threads.size == 1 && Thread.currentThread() !in encoder.threads)
    }

    @Test
    fun Nv12Frames_ReachTheEncoderAsTheGpuWroteThem() {
        val encoder = object : Recorder() {
            override val frameFormat = VideoFrameFormat.NV12
        }
        val queue = EncodeQueue(encoder, spec)
        queue.write { out -> repeat(6) { out.put(it, (10 + it).toByte()) } }
        queue.finish()
        assertEquals(listOf(List(6) { 10 + it }), encoder.frames)
    }

    @Test
    fun WithoutWaiting_ASlowEncoderNeverHoldsTheCaller() {
        val gate = Semaphore(0)
        val slow = object : Recorder() {
            override fun writeFrame(frame: ByteBuffer) = gate.acquire().also { super.writeFrame(frame) }
            override fun finish() = gate.acquire().also { super.finish() }
        }
        val queue = EncodeQueue(slow, spec)
        var written = 0
        awaitTrue { queue.isReady }
        while (queue.isReady) queue.write(frame(0)).also { written++ }
        assertFalse(queue.finish(wait = false))
        assertEquals(listOf("open"), slow.calls.toList())

        gate.release(written)
        repeat(20) {
            assertFalse(queue.finish(wait = false))
            Thread.sleep(5)
        }
        gate.release()
        awaitTrue { queue.finish(wait = false) }
        assertEquals(listOf("open") + List(written) { "frame" } + "finish", slow.calls)
    }

    private fun awaitTrue(condition: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000
        while (!condition()) {
            check(System.nanoTime() < end) { "timed out" }
            Thread.sleep(1)
        }
    }

    @Test
    fun EncoderFailure_IsRethrownToTheCaller() {
        val broken = object : Recorder() {
            override fun writeFrame(frame: ByteBuffer) = throw IOException("disk full")
        }
        val queue = EncodeQueue(broken, spec)
        val error = assertThrows<IOException> {
            repeat(10) { queue.write(frame(0)) }
            queue.finish()
        }
        assertEquals("disk full", error.message)
        queue.cancel()
        assertEquals("cancel", broken.calls.last())
    }

    @Test
    fun FailureToFinish_CanStillBeCancelled() {
        val broken = object : Recorder() {
            override fun finish() = throw IOException("exit code 1")
        }
        val queue = EncodeQueue(broken, spec)
        queue.write(frame(0))
        assertEquals("exit code 1", assertThrows<IOException> { queue.finish() }.message)
        queue.cancel()
        assertEquals("cancel", broken.calls.last())
    }
}
