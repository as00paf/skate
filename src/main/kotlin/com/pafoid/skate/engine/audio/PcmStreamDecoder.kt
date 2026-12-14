package com.pafoid.skate.engine.audio

/** Incremental PCM (16-bit interleaved) source. */
interface PcmStreamDecoder : AutoCloseable {
    val channels: Int
    val sampleRate: Int

    /** Fills [out] and returns the number of samples written (frames x channels); 0 at end of stream. */
    fun read(out: ShortArray): Int
    fun rewind()
}
