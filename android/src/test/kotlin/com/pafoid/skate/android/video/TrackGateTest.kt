package com.pafoid.skate.android.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException
import java.nio.ByteBuffer

class TrackGateTest {
    private class Sink : TrackSink<String> {
        val calls = ArrayList<String>()

        override fun addTrack(format: String): Int = (calls.size + 10).also { calls += "add $format" }

        override fun start() {
            calls += "start"
        }

        override fun write(track: Int, data: ByteBuffer, timeUs: Long, keyFrame: Boolean) {
            calls += "write $track ${data.get(data.position())}x${data.remaining()} @$timeUs $keyFrame"
        }

        override fun stop() {
            calls += "stop"
        }
    }

    private val sink = Sink()

    @Test
    fun samplesBeforeEveryFormatIsKnown_areCopied_andWrittenInOrderAfterTheStart() {
        val gate = TrackGate(2, sink)
        val reused = ByteBuffer.allocate(4)
        gate.format(1, "sound")
        gate.sample(1, reused.with(5), 0, true)
        gate.sample(1, reused.with(6), 21, true)
        assertEquals(listOf("add sound"), sink.calls)

        gate.format(0, "video")
        gate.sample(0, reused.with(7), 33, false)
        gate.finish()
        assertEquals(
            listOf(
                "add sound", "add video", "start", "write 10 5x3 @0 true", "write 10 6x3 @21 true",
                "write 11 7x3 @33 false", "stop",
            ),
            sink.calls,
        )
    }

    @Test
    fun aRepeatedFormat_addsNoTrack_andATimeBeforeTheStartIsZero() {
        val gate = TrackGate(1, sink)
        gate.format(0, "video")
        gate.format(0, "video again")
        gate.sample(0, ByteBuffer.wrap(byteArrayOf(1)), -20, true)
        assertEquals(listOf("add video", "start", "write 10 1x1 @0 true"), sink.calls)
    }

    @Test
    fun finishingBeforeTheStart_fails() {
        val gate = TrackGate(2, sink)
        gate.format(0, "video")
        assertThrows(IOException::class.java) { gate.finish() }
    }

    private fun ByteBuffer.with(value: Byte): ByteBuffer = apply {
        clear()
        put(1, value)
        position(1)
    }
}
