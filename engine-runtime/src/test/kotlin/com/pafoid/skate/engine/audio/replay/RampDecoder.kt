package com.pafoid.skate.engine.audio.replay

import com.pafoid.skate.engine.audio.PcmStreamDecoder

/** [frames] frames of [channels] channels whose every sample is its frame number (mod 32768). */
class RampDecoder(
    private val frames: Int,
    override val channels: Int = 1,
    override val sampleRate: Int = 1000,
) : PcmStreamDecoder {
    var position = 0
        private set
    var closed = false
        private set

    override fun read(out: ShortArray): Int {
        val n = minOf(out.size / channels, frames - position)
        for (f in 0 until n) for (c in 0 until channels) out[f * channels + c] = ((position + f) % 32768).toShort()
        position += n
        return n * channels
    }

    override fun rewind() {
        position = 0
    }

    override fun close() {
        closed = true
    }
}
