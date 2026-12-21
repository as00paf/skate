package com.pafoid.skate.android.audio

import java.nio.ShortBuffer

internal class PcmQueue(private val channels: Int, private val mono: Boolean) {
    private var samples = ShortArray(0)
    private var start = 0
    private var end = 0

    val outChannels: Int get() = if (mono) 1 else channels
    val isEmpty: Boolean get() = end - start < channels

    fun refill(source: ShortBuffer) {
        val count = source.remaining()
        if (samples.size < count) samples = ShortArray(count)
        source.get(samples, 0, count)
        start = 0
        end = count - count % channels
    }

    fun clear() {
        start = 0
        end = 0
    }

    fun take(out: ShortArray, offset: Int): Int {
        val frames = minOf((end - start) / channels, (out.size - offset) / outChannels)
        if (!mono) {
            System.arraycopy(samples, start, out, offset, frames * channels)
        } else {
            for (f in 0 until frames) {
                var sum = 0
                for (c in 0 until channels) sum += samples[start + f * channels + c]
                out[offset + f] = (sum / channels).toShort()
            }
        }
        start += frames * channels
        return frames * outChannels
    }
}
