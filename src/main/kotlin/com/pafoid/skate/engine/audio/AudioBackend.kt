package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.assets.data.OpenAlSourceApi
import com.pafoid.skate.engine.assets.data.SourceApi
import org.lwjgl.openal.AL10
import org.lwjgl.openal.AL11
import org.lwjgl.openal.SOFTLoopPoints

/** The OpenAL listener and global distance/doppler calls; replaceable so the listener is testable without natives. */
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

object OpenAlListenerApi : ListenerApi {
    override fun setPosition(x: Float, y: Float, z: Float) = AL10.alListener3f(AL10.AL_POSITION, x, y, z)
    override fun setVelocity(x: Float, y: Float, z: Float) = AL10.alListener3f(AL10.AL_VELOCITY, x, y, z)
    override fun setOrientation(forward: FloatArray, up: FloatArray) = AL10.alListenerfv(AL10.AL_ORIENTATION, forward + up)
    override fun disableDistanceModel() = AL10.alDistanceModel(AL10.AL_NONE)
    override fun setDopplerFactor(factor: Float) = AL10.alDopplerFactor(factor)
    override fun setSpeedOfSound(speed: Float) = AL11.alSpeedOfSound(speed)
}

/** Sample rate and length of a loaded buffer. */
data class BufferInfo(val sampleRate: Int, val frames: Long)

/** The OpenAL buffer calls for loop points (AUD-14); replaceable so they are testable without natives. */
interface BufferApi {
    /** Null when the buffer holds no data. */
    fun info(buffer: Int): BufferInfo?

    /**
     * Sets the frames a looping source repeats (`AL_SOFT_loop_points`). False when the extension is missing or the
     * buffer is attached to a source (OpenAL refuses the change then).
     */
    fun setLoopPoints(buffer: Int, startFrame: Long, endFrame: Long): Boolean
}

object OpenAlBufferApi : BufferApi {
    override fun info(buffer: Int): BufferInfo? {
        val rate = AL10.alGetBufferi(buffer, AL10.AL_FREQUENCY)
        val bytesPerFrame = AL10.alGetBufferi(buffer, AL10.AL_CHANNELS) * AL10.alGetBufferi(buffer, AL10.AL_BITS) / 8
        if (rate <= 0 || bytesPerFrame <= 0) return null
        return BufferInfo(rate, AL10.alGetBufferi(buffer, AL10.AL_SIZE).toLong() / bytesPerFrame)
    }

    override fun setLoopPoints(buffer: Int, startFrame: Long, endFrame: Long): Boolean {
        if (!AL10.alIsExtensionPresent("AL_SOFT_loop_points")) return false
        AL10.alGetError()
        AL11.alBufferiv(buffer, SOFTLoopPoints.AL_LOOP_POINTS_SOFT, intArrayOf(startFrame.toInt(), endFrame.toInt()))
        return AL10.alGetError() == AL10.AL_NO_ERROR
    }
}

/**
 * Every OpenAL entry point the audio runtime uses ([AudioEngine] and, through it, `AudioSystem`). Pass fakes to
 * run the real engine and system without an audio device, e.g. in scene play tests.
 */
class AudioBackend(
    val alc: AlcApi = OpenAlcApi,
    val listener: ListenerApi = OpenAlListenerApi,
    val sources: SourceApi = OpenAlSourceApi,
    val efx: EffectsApi = OpenAlEfxApi,
    val buffers: BufferApi = OpenAlBufferApi,
)
