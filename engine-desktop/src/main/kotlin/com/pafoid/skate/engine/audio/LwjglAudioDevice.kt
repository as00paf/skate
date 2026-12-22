package com.pafoid.skate.engine.audio

import org.lwjgl.openal.AL
import org.lwjgl.openal.AL10
import org.lwjgl.openal.AL11
import org.lwjgl.openal.ALC
import org.lwjgl.openal.ALC10
import org.lwjgl.openal.EXTEfx
import org.lwjgl.openal.SOFTLoopPoints
import org.lwjgl.openal.SOFTLoopback
import java.nio.ByteBuffer
import java.nio.IntBuffer
import java.nio.ShortBuffer

/** The only runtime file that imports `org.lwjgl.openal`; registered in `META-INF/services`. */
class LwjglAudioDevice : AudioDevice {
    override fun openDevice() = ALC10.alcOpenDevice(null as CharSequence?)
    override fun createContext(device: Long) = ALC10.alcCreateContext(device, null as IntBuffer?)
    override fun makeCurrent(context: Long) {
        ALC10.alcMakeContextCurrent(context)
    }
    override fun currentContext() = ALC10.alcGetCurrentContext()
    override fun createCapabilities(device: Long) {
        AL.createCapabilities(ALC.createCapabilities(device))
    }
    override fun destroyContext(context: Long) = ALC10.alcDestroyContext(context)
    override fun closeDevice(device: Long) {
        ALC10.alcCloseDevice(device)
    }

    override fun setPosition(x: Float, y: Float, z: Float) = AL10.alListener3f(AL10.AL_POSITION, x, y, z)
    override fun setVelocity(x: Float, y: Float, z: Float) = AL10.alListener3f(AL10.AL_VELOCITY, x, y, z)
    override fun setOrientation(forward: FloatArray, up: FloatArray) = AL10.alListenerfv(AL10.AL_ORIENTATION, forward + up)
    override fun disableDistanceModel() = AL10.alDistanceModel(AL10.AL_NONE)
    override fun setDopplerFactor(factor: Float) = AL10.alDopplerFactor(factor)
    override fun setSpeedOfSound(speed: Float) = AL11.alSpeedOfSound(speed)
    override fun setGain(gain: Float) = AL10.alListenerf(AL10.AL_GAIN, gain)

    override fun isLoopbackSupported(): Boolean =
        runCatching { ALC10.alcIsExtensionPresent(0L, "ALC_SOFT_loopback") }.getOrDefault(false)

    override fun openLoopbackDevice(): Long =
        if (isLoopbackSupported()) SOFTLoopback.alcLoopbackOpenDeviceSOFT(null as CharSequence?) else 0L

    override fun createLoopbackContext(device: Long, sampleRate: Int): Long {
        val stereo = SOFTLoopback.ALC_STEREO_SOFT
        val float = SOFTLoopback.ALC_FLOAT_SOFT
        val supported = device != 0L && SOFTLoopback.alcIsRenderFormatSupportedSOFT(device, sampleRate, stereo, float)
        if (!supported) return 0L
        val attributes = intArrayOf(
            ALC10.ALC_FREQUENCY, sampleRate,
            SOFTLoopback.ALC_FORMAT_CHANNELS_SOFT, stereo,
            SOFTLoopback.ALC_FORMAT_TYPE_SOFT, float,
            0,
        )
        return ALC10.alcCreateContext(device, attributes)
    }

    override fun renderSamples(device: Long, out: FloatArray, frames: Int) {
        require(out.size >= frames * 2) { "out holds ${out.size / 2} stereo frames, $frames asked" }
        SOFTLoopback.alcRenderSamplesSOFT(device, out, frames)
    }

    override fun genSource() = AL10.alGenSources()
    override fun deleteSource(id: Int) = AL10.alDeleteSources(id)
    override fun sourceInt(id: Int, param: Int, value: Int) = AL10.alSourcei(id, param, value)
    override fun sourceFloat(id: Int, param: Int, value: Float) = AL10.alSourcef(id, param, value)
    override fun source3f(id: Int, param: Int, x: Float, y: Float, z: Float) = AL10.alSource3f(id, param, x, y, z)
    override fun getSourceInt(id: Int, param: Int) = AL10.alGetSourcei(id, param)
    override fun play(id: Int) = AL10.alSourcePlay(id)
    override fun pause(id: Int) = AL10.alSourcePause(id)
    override fun stop(id: Int) = AL10.alSourceStop(id)
    override fun genBuffer() = AL10.alGenBuffers()
    override fun deleteBuffer(id: Int) = AL10.alDeleteBuffers(id)
    override fun bufferData(id: Int, stereo: Boolean, pcm: ShortArray, sampleRate: Int) =
        AL10.alBufferData(id, if (stereo) AL10.AL_FORMAT_STEREO16 else AL10.AL_FORMAT_MONO16, pcm, sampleRate)
    override fun queueBuffer(source: Int, buffer: Int) = AL10.alSourceQueueBuffers(source, buffer)
    override fun unqueueBuffer(source: Int) = AL10.alSourceUnqueueBuffers(source)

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

    override fun bufferData(buffer: Int, format: Int, data: ByteBuffer, sampleRate: Int) =
        AL10.alBufferData(buffer, format, data, sampleRate)

    override fun bufferData(buffer: Int, format: Int, data: ShortBuffer, sampleRate: Int) =
        AL10.alBufferData(buffer, format, data, sampleRate)

    override fun isSupported(): Boolean {
        return runCatching {
            val device = ALC10.alcGetContextsDevice(ALC10.alcGetCurrentContext())
            device != 0L && ALC10.alcIsExtensionPresent(device, "ALC_EXT_EFX")
        }.getOrDefault(false)
    }

    override fun createSlot() = EXTEfx.alGenAuxiliaryEffectSlots()

    override fun createReverbEffect(): Int {
        val effect = EXTEfx.alGenEffects()
        EXTEfx.alEffecti(effect, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_REVERB)
        return effect
    }

    override fun setReverbParams(effect: Int, params: ReverbParams) {
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_DENSITY, params.density)
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_DIFFUSION, params.diffusion)
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_GAIN, params.gain)
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_GAINHF, params.gainHF)
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_DECAY_TIME, params.decayTime)
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_REFLECTIONS_GAIN, params.reflectionsGain)
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_LATE_REVERB_GAIN, params.lateReverbGain)
    }

    override fun attachEffect(slot: Int, effect: Int) =
        EXTEfx.alAuxiliaryEffectSloti(slot, EXTEfx.AL_EFFECTSLOT_EFFECT, effect)

    override fun createFilter(): Int {
        val filter = EXTEfx.alGenFilters()
        EXTEfx.alFilteri(filter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS)
        return filter
    }

    override fun setLowPass(filter: Int, gain: Float, gainHF: Float) {
        EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAIN, gain)
        EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAINHF, gainHF)
    }

    override fun setDirectFilter(source: Int, filter: Int) =
        AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, filter)

    override fun setSend(source: Int, slot: Int, filter: Int) =
        AL11.alSource3i(source, EXTEfx.AL_AUXILIARY_SEND_FILTER, slot, 0, filter)

    override fun deleteSlot(slot: Int) = EXTEfx.alDeleteAuxiliaryEffectSlots(slot)
    override fun deleteEffect(effect: Int) = EXTEfx.alDeleteEffects(effect)
    override fun deleteFilter(filter: Int) = EXTEfx.alDeleteFilters(filter)
}
