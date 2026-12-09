package com.pafoid.skate.engine.assets.decode

import com.pafoid.skate.engine.audio.PcmStreamDecoder

/** Interleaved PCM in the platform's byte order: 8-bit unsigned or 16-bit signed samples. */
class DecodedAudio(val pcm: ByteArray, val channels: Int, val bitsPerSample: Int, val sampleRate: Int) {
    val durationInSeconds: Float get() = pcm.size.toFloat() / (channels * bitsPerSample / 8) / sampleRate
}

/**
 * Sound file decoding at run time (TLG-12 §6 slice 4): `javax.sound` for WAV, stb_vorbis for Ogg and JavaMP3 on
 * the desktop. Failures are [java.io.IOException]s.
 */
interface AudioDecoder {
    /** Lower-case file extensions [decode] reads. */
    val extensions: Set<String>

    /** The whole sound file at [path], 1 or 2 channels of 8 or 16 bits. */
    fun decode(path: String): DecodedAudio

    /** An incremental 16-bit decoder for a long file at [path]; [mono] downmixes it (positional sources). */
    fun openStream(path: String, mono: Boolean = false): PcmStreamDecoder
}
