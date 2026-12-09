package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.assets.data.SourceApi
import java.nio.ByteBuffer
import java.nio.ShortBuffer

/** The listener and global distance/doppler calls of an [AudioDevice]. */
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

/** Sample rate and length of a loaded buffer. */
data class BufferInfo(val sampleRate: Int, val frames: Long)

/** The static buffer calls of an [AudioDevice]: loop points (AUD-14) and uploads. */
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

    /** Fills a static buffer with 16-bit samples (`alBufferData`). */
    fun bufferData(buffer: Int, format: Int, data: ShortBuffer, sampleRate: Int)
}

/**
 * An [AudioDevice] put together from its parts, each [AudioDevices.default]'s unless given: pass fakes to run the real
 * engine and `AudioSystem` without an audio device, e.g. in scene play tests.
 */
class AudioBackend(
    val alc: AlcApi = AudioDevices.default,
    val listener: ListenerApi = AudioDevices.default,
    val sources: SourceApi = AudioDevices.default,
    val efx: EffectsApi = AudioDevices.default,
    val buffers: BufferApi = AudioDevices.default,
) : AudioDevice, AlcApi by alc, ListenerApi by listener, SourceApi by sources, EffectsApi by efx, BufferApi by buffers
