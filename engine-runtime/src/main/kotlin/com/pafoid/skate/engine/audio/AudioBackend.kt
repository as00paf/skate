package com.pafoid.skate.engine.audio

import java.nio.ByteBuffer
import java.nio.ShortBuffer

interface ListenerApi {
    fun setPosition(x: Float, y: Float, z: Float)
    fun setVelocity(x: Float, y: Float, z: Float)
    /** [forward] then [up], 3 floats each. */
    fun setOrientation(forward: FloatArray, up: FloatArray)
    /** Turns OpenAL's own distance model off: attenuation is computed per source in [SpatialAudio]. */
    fun disableDistanceModel()
    fun setDopplerFactor(factor: Float)
    fun setSpeedOfSound(speed: Float)
}

data class BufferInfo(val sampleRate: Int, val frames: Long)

interface BufferApi {
    /** Null when the buffer holds no data. */
    fun info(buffer: Int): BufferInfo?

    /**
     * Sets the frames a looping source repeats (`AL_SOFT_loop_points`). False when the extension is missing or the
     * buffer is attached to a source (OpenAL refuses the change then).
     */
    fun setLoopPoints(buffer: Int, startFrame: Long, endFrame: Long): Boolean

    /** Fills a static buffer (`alBufferData`); [format] is one of [Al]'s `FORMAT_*`. */
    fun bufferData(buffer: Int, format: Int, data: ByteBuffer, sampleRate: Int)

    fun bufferData(buffer: Int, format: Int, data: ShortBuffer, sampleRate: Int)
}
