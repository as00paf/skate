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

    /** The listener's `AL_GAIN`: scales everything this context plays. A binding without it cannot mute the output. */
    fun setGain(gain: Float) {}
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

/**
 * `ALC_SOFT_loopback`: a device that mixes into memory instead of a sound card, so audio can be rendered offline
 * (replay export). The defaults are a binding without the extension: [isLoopbackSupported] is false and nothing opens.
 */
interface LoopbackApi {
    fun isLoopbackSupported(): Boolean = false

    /** A loopback device, or 0. */
    fun openLoopbackDevice(): Long = 0L

    /** A context on loopback [device] rendering [sampleRate] Hz stereo 32-bit float, or 0 when it cannot. */
    fun createLoopbackContext(device: Long, sampleRate: Int): Long = 0L

    /** Mixes the next [frames] stereo frames of loopback [device] into [out] (interleaved, `2 * frames` floats). */
    fun renderSamples(device: Long, out: FloatArray, frames: Int) {
        out.fill(0f, 0, frames * 2)
    }
}
