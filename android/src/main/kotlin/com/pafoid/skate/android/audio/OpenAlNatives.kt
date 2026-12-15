package com.pafoid.skate.android.audio

import java.nio.Buffer

/**
 * The OpenAL Soft calls [OpenAlDevice] makes, one per JNI function in `src/main/cpp/skate_openal_jni.c`. EFX and
 * extension enums stay on the C side (its headers); parameters here are the core AL values the engine passes ([com.pafoid.skate.engine.audio.Al]).
 * An interface so [OpenAlDevice]'s logic runs in JVM tests on a fake.
 */
interface OpenAlNatives {
    fun alcOpenDevice(): Long
    fun alcCreateContext(device: Long): Long
    fun alcMakeContextCurrent(context: Long): Boolean
    fun alcGetCurrentContext(): Long
    fun alcDestroyContext(context: Long)
    fun alcCloseDevice(device: Long): Boolean
    /** ALC_EXT_EFX on the current context's device; false without a current context. */
    fun efxPresent(): Boolean
    fun alGetError(): Int

    fun listenerPosition(x: Float, y: Float, z: Float)
    fun listenerVelocity(x: Float, y: Float, z: Float)
    fun listenerOrientation(fx: Float, fy: Float, fz: Float, ux: Float, uy: Float, uz: Float)
    fun disableDistanceModel()
    fun alDopplerFactor(factor: Float)
    fun alSpeedOfSound(speed: Float)

    fun alGenSource(): Int
    fun alDeleteSource(id: Int)
    fun alSourcei(id: Int, param: Int, value: Int)
    fun alSourcef(id: Int, param: Int, value: Float)
    fun alSource3f(id: Int, param: Int, x: Float, y: Float, z: Float)
    fun alGetSourcei(id: Int, param: Int): Int
    fun alSourcePlay(id: Int)
    fun alSourcePause(id: Int)
    fun alSourceStop(id: Int)
    fun alSourceQueueBuffer(source: Int, buffer: Int)
    fun alSourceUnqueueBuffer(source: Int): Int

    fun alGenBuffer(): Int
    fun alDeleteBuffer(id: Int)
    /** [count] shorts of [pcm] from [offset]. */
    fun bufferShorts(buffer: Int, format: Int, pcm: ShortArray, offset: Int, count: Int, rate: Int)
    /** [count] bytes of [bytes] from [offset]. */
    fun bufferBytes(buffer: Int, format: Int, bytes: ByteArray, offset: Int, count: Int, rate: Int)
    /** [byteCount] bytes of the direct buffer [direct] from [byteOffset]. */
    fun bufferDirect(buffer: Int, format: Int, direct: Buffer, byteOffset: Int, byteCount: Int, rate: Int)
    fun bufferRate(buffer: Int): Int
    /** -1 when the buffer holds no data. */
    fun bufferFrames(buffer: Int): Long
    /** False when AL_SOFT_loop_points is missing or OpenAL refuses the points. */
    fun setLoopPoints(buffer: Int, start: Int, end: Int): Boolean

    fun efxGenSlot(): Int
    fun efxDeleteSlot(slot: Int)
    /** A new effect of type reverb. */
    fun efxGenReverb(): Int
    fun efxSetReverb(
        effect: Int, density: Float, diffusion: Float, gain: Float, gainHF: Float,
        decayTime: Float, reflectionsGain: Float, lateReverbGain: Float,
    )
    fun efxDeleteEffect(effect: Int)
    fun efxAttach(slot: Int, effect: Int)
    /** A new filter of type low-pass. */
    fun efxGenLowPass(): Int
    fun efxSetLowPass(filter: Int, gain: Float, gainHF: Float)
    fun efxDeleteFilter(filter: Int)
    fun efxDirectFilter(source: Int, filter: Int)
    fun efxSend(source: Int, slot: Int, filter: Int)
}

/** The natives in `libskate_openal.so`, which links `libopenal.so` (OpenAL Soft with its Oboe/AAudio backend). */
object OpenAlJni : OpenAlNatives {
    /** Loads the libraries; null (logged) when they are missing, e.g. an APK built without the native build. */
    fun loadOrNull(): OpenAlNatives? = try {
        System.loadLibrary("skate_openal")
        this
    } catch (e: UnsatisfiedLinkError) {
        System.err.println("OpenAL Soft not loaded, audio is silent: ${e.message}")
        null
    }

    external override fun alcOpenDevice(): Long
    external override fun alcCreateContext(device: Long): Long
    external override fun alcMakeContextCurrent(context: Long): Boolean
    external override fun alcGetCurrentContext(): Long
    external override fun alcDestroyContext(context: Long)
    external override fun alcCloseDevice(device: Long): Boolean
    external override fun efxPresent(): Boolean
    external override fun alGetError(): Int

    external override fun listenerPosition(x: Float, y: Float, z: Float)
    external override fun listenerVelocity(x: Float, y: Float, z: Float)
    external override fun listenerOrientation(fx: Float, fy: Float, fz: Float, ux: Float, uy: Float, uz: Float)
    external override fun disableDistanceModel()
    external override fun alDopplerFactor(factor: Float)
    external override fun alSpeedOfSound(speed: Float)

    external override fun alGenSource(): Int
    external override fun alDeleteSource(id: Int)
    external override fun alSourcei(id: Int, param: Int, value: Int)
    external override fun alSourcef(id: Int, param: Int, value: Float)
    external override fun alSource3f(id: Int, param: Int, x: Float, y: Float, z: Float)
    external override fun alGetSourcei(id: Int, param: Int): Int
    external override fun alSourcePlay(id: Int)
    external override fun alSourcePause(id: Int)
    external override fun alSourceStop(id: Int)
    external override fun alSourceQueueBuffer(source: Int, buffer: Int)
    external override fun alSourceUnqueueBuffer(source: Int): Int

    external override fun alGenBuffer(): Int
    external override fun alDeleteBuffer(id: Int)
    external override fun bufferShorts(buffer: Int, format: Int, pcm: ShortArray, offset: Int, count: Int, rate: Int)
    external override fun bufferBytes(buffer: Int, format: Int, bytes: ByteArray, offset: Int, count: Int, rate: Int)
    external override fun bufferDirect(buffer: Int, format: Int, direct: Buffer, byteOffset: Int, byteCount: Int, rate: Int)
    external override fun bufferRate(buffer: Int): Int
    external override fun bufferFrames(buffer: Int): Long
    external override fun setLoopPoints(buffer: Int, start: Int, end: Int): Boolean

    external override fun efxGenSlot(): Int
    external override fun efxDeleteSlot(slot: Int)
    external override fun efxGenReverb(): Int
    external override fun efxSetReverb(
        effect: Int, density: Float, diffusion: Float, gain: Float, gainHF: Float,
        decayTime: Float, reflectionsGain: Float, lateReverbGain: Float,
    )
    external override fun efxDeleteEffect(effect: Int)
    external override fun efxAttach(slot: Int, effect: Int)
    external override fun efxGenLowPass(): Int
    external override fun efxSetLowPass(filter: Int, gain: Float, gainHF: Float)
    external override fun efxDeleteFilter(filter: Int)
    external override fun efxDirectFilter(source: Int, filter: Int)
    external override fun efxSend(source: Int, slot: Int, filter: Int)
}
