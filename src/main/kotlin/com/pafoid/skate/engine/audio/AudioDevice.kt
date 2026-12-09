package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.assets.data.SourceApi
import java.nio.ByteBuffer
import java.nio.ShortBuffer
import java.util.ServiceLoader

/**
 * Every AL, ALC and EFX call the engine makes (AUD-25, TLG-12 §6 slice 4), so a platform can supply its own OpenAL:
 * LWJGL's on the desktop ([LwjglAudioDevice]), OpenAL Soft through JNI on Android (AND-5). Parameters and enum values
 * are OpenAL's ([Al]), so any OpenAL binding implements it call for call.
 *
 * The parts stay separate interfaces so tests can fake one of them ([AudioBackend] puts them back together).
 */
interface AudioDevice : AlcApi, ListenerApi, SourceApi, EffectsApi, BufferApi

/**
 * The platform's [AudioDevice], chosen once at first use: the first one registered as a `java.util.ServiceLoader`
 * service (the desktop registers [LwjglAudioDevice]), else [SilentAudioDevice].
 */
object AudioDevices {
    val default: AudioDevice by lazy { select(AudioDevices::class.java.classLoader) }

    /** The first [AudioDevice] service [loader] finds, else [SilentAudioDevice]. */
    internal fun select(loader: ClassLoader?): AudioDevice =
        ServiceLoader.load(AudioDevice::class.java, loader).firstOrNull() ?: SilentAudioDevice
}

/**
 * No audio output: [openDevice] fails, so `AudioEngine.init` returns false and the game runs silent, as on a desktop
 * without a sound card. Every other call does nothing.
 */
object SilentAudioDevice : AudioDevice {
    override fun openDevice() = 0L
    override fun createContext(device: Long) = 0L
    override fun makeCurrent(context: Long) = Unit
    override fun currentContext() = 0L
    override fun createCapabilities(device: Long) = Unit
    override fun destroyContext(context: Long) = Unit
    override fun closeDevice(device: Long) = Unit

    override fun setPosition(x: Float, y: Float, z: Float) = Unit
    override fun setVelocity(x: Float, y: Float, z: Float) = Unit
    override fun setOrientation(forward: FloatArray, up: FloatArray) = Unit
    override fun disableDistanceModel() = Unit
    override fun setDopplerFactor(factor: Float) = Unit
    override fun setSpeedOfSound(speed: Float) = Unit

    override fun genSource() = 0
    override fun deleteSource(id: Int) = Unit
    override fun sourceInt(id: Int, param: Int, value: Int) = Unit
    override fun sourceFloat(id: Int, param: Int, value: Float) = Unit
    override fun source3f(id: Int, param: Int, x: Float, y: Float, z: Float) = Unit
    override fun getSourceInt(id: Int, param: Int) = if (param == Al.SOURCE_STATE) Al.STOPPED else 0
    override fun play(id: Int) = Unit
    override fun pause(id: Int) = Unit
    override fun stop(id: Int) = Unit
    override fun genBuffer() = 0
    override fun deleteBuffer(id: Int) = Unit
    override fun bufferData(id: Int, stereo: Boolean, pcm: ShortArray, sampleRate: Int) = Unit
    override fun queueBuffer(source: Int, buffer: Int) = Unit
    override fun unqueueBuffer(source: Int) = 0

    override fun isSupported() = false
    override fun createSlot() = 0
    override fun createReverbEffect() = 0
    override fun setReverbParams(effect: Int, params: ReverbParams) = Unit
    override fun attachEffect(slot: Int, effect: Int) = Unit
    override fun createFilter() = 0
    override fun setLowPass(filter: Int, gain: Float, gainHF: Float) = Unit
    override fun setDirectFilter(source: Int, filter: Int) = Unit
    override fun setSend(source: Int, slot: Int, filter: Int) = Unit
    override fun deleteSlot(slot: Int) = Unit
    override fun deleteEffect(effect: Int) = Unit
    override fun deleteFilter(filter: Int) = Unit

    override fun info(buffer: Int): BufferInfo? = null
    override fun setLoopPoints(buffer: Int, startFrame: Long, endFrame: Long) = false
    override fun bufferData(buffer: Int, format: Int, data: ByteBuffer, sampleRate: Int) = Unit
    override fun bufferData(buffer: Int, format: Int, data: ShortBuffer, sampleRate: Int) = Unit
}

/** The OpenAL 1.1 enum values the engine passes through [AudioDevice] (the spec's, so every binding agrees). */
object Al {
    const val FALSE = 0
    const val TRUE = 1
    const val SOURCE_RELATIVE = 0x202
    const val PITCH = 0x1003
    const val POSITION = 0x1004
    const val VELOCITY = 0x1006
    const val LOOPING = 0x1007
    const val BUFFER = 0x1009
    const val GAIN = 0x100A
    const val SOURCE_STATE = 0x1010
    const val INITIAL = 0x1011
    const val PLAYING = 0x1012
    const val PAUSED = 0x1013
    const val STOPPED = 0x1014
    const val BUFFERS_QUEUED = 0x1015
    const val BUFFERS_PROCESSED = 0x1016
    const val FORMAT_MONO8 = 0x1100
    const val FORMAT_MONO16 = 0x1101
    const val FORMAT_STEREO8 = 0x1102
    const val FORMAT_STEREO16 = 0x1103
}
