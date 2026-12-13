package com.pafoid.skate.engine.assets.decode

import com.pafoid.skate.engine.audio.PcmStreamDecoder

/** Interleaved PCM in the platform's byte order: 8-bit unsigned or 16-bit signed samples. */
class DecodedAudio(val pcm: ByteArray, val channels: Int, val bitsPerSample: Int, val sampleRate: Int) {
    val durationInSeconds: Float get() = pcm.size.toFloat() / (channels * bitsPerSample / 8) / sampleRate
}

/** Failures are [java.io.IOException]s. */
interface AudioDecoder {
    val extensions: Set<String>

    /** 1 or 2 channels of 8 or 16 bits. */
    fun decode(path: String): DecodedAudio

    /** 16-bit; [mono] downmixes it (positional sources). */
    fun openStream(path: String, mono: Boolean = false): PcmStreamDecoder
}
