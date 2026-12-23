package com.pafoid.skate.android.video

import java.io.IOException
import java.nio.ByteBuffer

internal interface TrackSink<F> {
    fun addTrack(format: F): Int

    fun start()

    fun write(track: Int, data: ByteBuffer, timeUs: Long, keyFrame: Boolean)

    fun stop()
}

internal class TrackGate<F>(tracks: Int, private val sink: TrackSink<F>) {
    private class Sample(val track: Int, val data: ByteBuffer, val timeUs: Long, val keyFrame: Boolean)

    private val numbers = arrayOfNulls<Int>(tracks)
    private val waiting = ArrayDeque<Sample>()
    private var started = false

    @Synchronized
    fun format(track: Int, format: F) {
        if (numbers[track] != null) return
        numbers[track] = sink.addTrack(format)
        if (numbers.any { it == null }) return
        sink.start()
        started = true
        while (waiting.isNotEmpty()) write(waiting.removeFirst())
    }

    @Synchronized
    fun sample(track: Int, data: ByteBuffer, timeUs: Long, keyFrame: Boolean) {
        val time = timeUs.coerceAtLeast(0L)
        if (started) {
            write(Sample(track, data, time, keyFrame))
        } else {
            val copy = ByteBuffer.allocateDirect(data.remaining()).put(data)
            copy.flip()
            waiting += Sample(track, copy, time, keyFrame)
        }
    }

    @Synchronized
    fun finish() {
        if (!started) throw IOException("The encoder produced no video")
        sink.stop()
    }

    private fun write(sample: Sample) {
        val number = checkNotNull(numbers[sample.track]) { "track ${sample.track} has no format" }
        sink.write(number, sample.data, sample.timeUs, sample.keyFrame)
    }
}
