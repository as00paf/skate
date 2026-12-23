package com.pafoid.skate.android.audio

import com.pafoid.skate.engine.audio.Al
import com.pafoid.skate.engine.audio.AudioDevice
import com.pafoid.skate.engine.audio.BufferInfo
import com.pafoid.skate.engine.audio.ReverbParams
import com.pafoid.skate.engine.audio.SilentAudioDevice
import java.nio.ByteBuffer
import java.nio.ShortBuffer

class AndroidAudioDevice(natives: OpenAlNatives?) : AudioDevice by (natives?.let(::OpenAlDevice) ?: SilentAudioDevice) {
    constructor() : this(OpenAlJni.loadOrNull())
}

class OpenAlDevice(private val al: OpenAlNatives) : AudioDevice {
    override fun openDevice() = al.alcOpenDevice()
    override fun createContext(device: Long) = al.alcCreateContext(device)
    override fun makeCurrent(context: Long) {
        al.alcMakeContextCurrent(context)
    }
    override fun currentContext() = al.alcGetCurrentContext()
    override fun createCapabilities(device: Long) = Unit
    override fun destroyContext(context: Long) = al.alcDestroyContext(context)
    override fun closeDevice(device: Long) {
        al.alcCloseDevice(device)
    }

    override fun isLoopbackSupported() = al.loopbackPresent()
    override fun openLoopbackDevice() = if (al.loopbackPresent()) al.loopbackOpenDevice() else 0L
    override fun createLoopbackContext(device: Long, sampleRate: Int) =
        if (device == 0L) 0L else al.loopbackCreateContext(device, sampleRate)
    override fun renderSamples(device: Long, out: FloatArray, frames: Int) {
        require(out.size >= frames * 2) { "out holds ${out.size / 2} stereo frames, $frames asked" }
        al.loopbackRender(device, out, frames)
    }

    override fun setPosition(x: Float, y: Float, z: Float) = al.listenerPosition(x, y, z)
    override fun setVelocity(x: Float, y: Float, z: Float) = al.listenerVelocity(x, y, z)
    override fun setOrientation(forward: FloatArray, up: FloatArray) =
        al.listenerOrientation(forward[0], forward[1], forward[2], up[0], up[1], up[2])
    override fun disableDistanceModel() = al.disableDistanceModel()
    override fun setDopplerFactor(factor: Float) = al.alDopplerFactor(factor)
    override fun setSpeedOfSound(speed: Float) = al.alSpeedOfSound(speed)

    override fun genSource() = al.alGenSource()
    override fun deleteSource(id: Int) = al.alDeleteSource(id)
    override fun sourceInt(id: Int, param: Int, value: Int) = al.alSourcei(id, param, value)
    override fun sourceFloat(id: Int, param: Int, value: Float) = al.alSourcef(id, param, value)
    override fun source3f(id: Int, param: Int, x: Float, y: Float, z: Float) = al.alSource3f(id, param, x, y, z)
    override fun getSourceInt(id: Int, param: Int) = al.alGetSourcei(id, param)
    override fun play(id: Int) = al.alSourcePlay(id)
    override fun pause(id: Int) = al.alSourcePause(id)
    override fun stop(id: Int) = al.alSourceStop(id)
    override fun genBuffer() = al.alGenBuffer()
    override fun deleteBuffer(id: Int) = al.alDeleteBuffer(id)
    override fun bufferData(id: Int, stereo: Boolean, pcm: ShortArray, sampleRate: Int) =
        al.bufferShorts(id, if (stereo) Al.FORMAT_STEREO16 else Al.FORMAT_MONO16, pcm, 0, pcm.size, sampleRate)
    override fun queueBuffer(source: Int, buffer: Int) = al.alSourceQueueBuffer(source, buffer)
    override fun unqueueBuffer(source: Int) = al.alSourceUnqueueBuffer(source)

    override fun info(buffer: Int): BufferInfo? {
        val rate = al.bufferRate(buffer)
        val frames = al.bufferFrames(buffer)
        if (rate <= 0 || frames < 0) return null
        return BufferInfo(rate, frames)
    }

    override fun setLoopPoints(buffer: Int, startFrame: Long, endFrame: Long) =
        al.setLoopPoints(buffer, startFrame.toInt(), endFrame.toInt())

    override fun bufferData(buffer: Int, format: Int, data: ByteBuffer, sampleRate: Int) = when {
        data.isDirect -> al.bufferDirect(buffer, format, data, data.position(), data.remaining(), sampleRate)
        data.hasArray() ->
            al.bufferBytes(buffer, format, data.array(), data.arrayOffset() + data.position(), data.remaining(), sampleRate)
        else -> {
            val copy = ByteArray(data.remaining()).also { data.duplicate().get(it) }
            al.bufferBytes(buffer, format, copy, 0, copy.size, sampleRate)
        }
    }

    override fun bufferData(buffer: Int, format: Int, data: ShortBuffer, sampleRate: Int) = when {
        data.isDirect ->
            al.bufferDirect(buffer, format, data, data.position() * Short.SIZE_BYTES, data.remaining() * Short.SIZE_BYTES, sampleRate)
        data.hasArray() ->
            al.bufferShorts(buffer, format, data.array(), data.arrayOffset() + data.position(), data.remaining(), sampleRate)
        else -> {
            val copy = ShortArray(data.remaining()).also { data.duplicate().get(it) }
            al.bufferShorts(buffer, format, copy, 0, copy.size, sampleRate)
        }
    }

    override fun isSupported() = al.efxPresent()
    override fun createSlot() = al.efxGenSlot()
    override fun createReverbEffect() = al.efxGenReverb()
    override fun setReverbParams(effect: Int, params: ReverbParams) = with(params) {
        al.efxSetReverb(effect, density, diffusion, gain, gainHF, decayTime, reflectionsGain, lateReverbGain)
    }
    override fun attachEffect(slot: Int, effect: Int) = al.efxAttach(slot, effect)
    override fun createFilter() = al.efxGenLowPass()
    override fun setLowPass(filter: Int, gain: Float, gainHF: Float) = al.efxSetLowPass(filter, gain, gainHF)
    override fun setDirectFilter(source: Int, filter: Int) = al.efxDirectFilter(source, filter)
    override fun setSend(source: Int, slot: Int, filter: Int) = al.efxSend(source, slot, filter)
    override fun deleteSlot(slot: Int) = al.efxDeleteSlot(slot)
    override fun deleteEffect(effect: Int) = al.efxDeleteEffect(effect)
    override fun deleteFilter(filter: Int) = al.efxDeleteFilter(filter)
}
