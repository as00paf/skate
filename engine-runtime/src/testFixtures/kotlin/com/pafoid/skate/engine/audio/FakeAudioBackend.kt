package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.assets.data.SourceApi
import org.joml.Vector3f
import org.lwjgl.openal.AL10.AL_BUFFER
import org.lwjgl.openal.AL10.AL_BUFFERS_PROCESSED
import org.lwjgl.openal.AL10.AL_BUFFERS_QUEUED
import org.lwjgl.openal.AL10.AL_GAIN
import org.lwjgl.openal.AL10.AL_INITIAL
import org.lwjgl.openal.AL10.AL_LOOPING
import org.lwjgl.openal.AL10.AL_PAUSED
import org.lwjgl.openal.AL10.AL_PITCH
import org.lwjgl.openal.AL10.AL_PLAYING
import org.lwjgl.openal.AL10.AL_POSITION
import org.lwjgl.openal.AL10.AL_SOURCE_RELATIVE
import org.lwjgl.openal.AL10.AL_SOURCE_STATE
import org.lwjgl.openal.AL10.AL_STOPPED
import org.lwjgl.openal.AL10.AL_TRUE

/**
 * In-memory OpenAL for tests, a fake `AudioDevice`: `AudioEngine(logger, FakeAudioBackend().backend)` runs the real engine and
 * `AudioSystem` without natives, and records what a device would hear (live sources, gains, listener).
 * Reading the AL constants is fine without natives (they are compile-time ints).
 */
class FakeAudioBackend {

    class Source(val id: Int) {
        var state = AL_INITIAL
        var gain = 1f
        var pitch = 1f
        var looping = false
        var relative = false
        var buffer = 0

        /** What `AL_SAMPLE_OFFSET` reports. */
        var sampleOffset = 0
        val position = Vector3f()
        val isPlaying get() = state == AL_PLAYING
        /** Streamed buffers waiting to play, and those already played (until unqueued). */
        val queued = ArrayDeque<Int>()
        val processed = ArrayDeque<Int>()
    }

    class Upload(val bufferId: Int, val stereo: Boolean, val samples: Int, val sampleRate: Int)

    val uploads = mutableListOf<Upload>()

    /** Simulates playback time passing: every queued buffer of [sourceId] has been played. */
    fun playQueued(sourceId: Int) {
        val s = sources[sourceId] ?: return
        s.processed.addAll(s.queued)
        s.queued.clear()
    }

    val sources = linkedMapOf<Int, Source>()
    val listenerPosition = Vector3f()
    val listenerForward = Vector3f(0f, 0f, -1f)
    var distanceModelDisabled = false
    var openAlDopplerFactor = 1f

    /** The listener's `AL_GAIN` (0 = output muted). */
    var listenerGain = 1f

    val playing: List<Source> get() = sources.values.filter { it.isPlaying }

    private var nextSource = 1
    private var nextBuffer = 1000

    val alc = object : AlcApi {
        var current = 0L
        override fun openDevice() = 1L
        override fun createContext(device: Long) = 2L
        override fun makeCurrent(context: Long) { current = context }
        override fun currentContext() = current
        override fun createCapabilities(device: Long) {}
        override fun destroyContext(context: Long) {}
        override fun closeDevice(device: Long) {}
    }

    val listener = object : ListenerApi {
        override fun setPosition(x: Float, y: Float, z: Float) { listenerPosition.set(x, y, z) }
        override fun setVelocity(x: Float, y: Float, z: Float) {}
        override fun setOrientation(forward: FloatArray, up: FloatArray) { listenerForward.set(forward[0], forward[1], forward[2]) }
        override fun disableDistanceModel() { distanceModelDisabled = true }
        override fun setDopplerFactor(factor: Float) { openAlDopplerFactor = factor }
        override fun setSpeedOfSound(speed: Float) {}
        override fun setGain(gain: Float) { listenerGain = gain }
    }

    val sourceApi = object : SourceApi {
        override fun genSource() = nextSource++.also { sources[it] = Source(it) }
        override fun deleteSource(id: Int) { sources.remove(id) }
        override fun sourceInt(id: Int, param: Int, value: Int) {
            val s = sources[id] ?: return
            when (param) {
                AL_LOOPING -> s.looping = value == AL_TRUE
                AL_SOURCE_RELATIVE -> s.relative = value == AL_TRUE
                AL_BUFFER -> s.buffer = value
                Al.SAMPLE_OFFSET -> s.sampleOffset = value
            }
        }
        override fun sourceFloat(id: Int, param: Int, value: Float) {
            val s = sources[id] ?: return
            when (param) {
                AL_GAIN -> s.gain = value
                AL_PITCH -> s.pitch = value
            }
        }
        override fun source3f(id: Int, param: Int, x: Float, y: Float, z: Float) {
            if (param == AL_POSITION) sources[id]?.position?.set(x, y, z)
        }
        override fun getSourceInt(id: Int, param: Int) = when (param) {
            AL_SOURCE_STATE -> sources[id]?.state ?: AL_STOPPED
            AL_BUFFERS_QUEUED -> sources[id]?.let { it.queued.size + it.processed.size } ?: 0
            AL_BUFFERS_PROCESSED -> sources[id]?.processed?.size ?: 0
            Al.SAMPLE_OFFSET -> sources[id]?.sampleOffset ?: 0
            else -> 0
        }
        override fun play(id: Int) { sources[id]?.state = AL_PLAYING }
        override fun pause(id: Int) { sources[id]?.state = AL_PAUSED }
        override fun stop(id: Int) { sources[id]?.state = AL_STOPPED }
        override fun genBuffer() = nextBuffer++
        override fun deleteBuffer(id: Int) {}
        override fun bufferData(id: Int, stereo: Boolean, pcm: ShortArray, sampleRate: Int) {
            uploads += Upload(id, stereo, pcm.size, sampleRate)
        }
        override fun queueBuffer(source: Int, buffer: Int) { sources[source]?.queued?.addLast(buffer) }
        override fun unqueueBuffer(source: Int) = sources[source]?.processed?.removeFirstOrNull() ?: 0
    }

    val efx = object : EffectsApi {
        override fun isSupported() = false
        override fun createSlot() = 0
        override fun createReverbEffect() = 0
        override fun setReverbParams(effect: Int, params: ReverbParams) {}
        override fun attachEffect(slot: Int, effect: Int) {}
        override fun createFilter() = 0
        override fun setLowPass(filter: Int, gain: Float, gainHF: Float) {}
        override fun setDirectFilter(source: Int, filter: Int) {}
        override fun setSend(source: Int, slot: Int, filter: Int) {}
        override fun deleteSlot(slot: Int) {}
        override fun deleteEffect(effect: Int) {}
        override fun deleteFilter(filter: Int) {}
    }

    /** Sample rate and frames of each buffer id (unknown ids have no data). */
    val bufferInfo = mutableMapOf<Int, BufferInfo>()

    /** Loop points set per buffer, as `start to end` frames. */
    val loopPoints = mutableMapOf<Int, Pair<Long, Long>>()

    /** False makes every loop-point change fail, like a driver without `AL_SOFT_loop_points`. */
    var loopPointsSupported = true

    /** Static buffer uploads (`SoundLoader`): buffer id to AL format and byte size. */
    val staticUploads = mutableMapOf<Int, Pair<Int, Int>>()

    val buffers = object : BufferApi {
        override fun info(buffer: Int) = bufferInfo[buffer]
        override fun bufferData(buffer: Int, format: Int, data: java.nio.ByteBuffer, sampleRate: Int) {
            staticUploads[buffer] = format to data.remaining()
        }
        override fun bufferData(buffer: Int, format: Int, data: java.nio.ShortBuffer, sampleRate: Int) {
            staticUploads[buffer] = format to data.remaining() * 2
        }
        override fun setLoopPoints(buffer: Int, startFrame: Long, endFrame: Long): Boolean {
            if (!loopPointsSupported) return false
            loopPoints[buffer] = startFrame to endFrame
            return true
        }
    }

    /** Whether the fake has `ALC_SOFT_loopback`; off by default, like a binding without it. */
    var loopbackSupported = false

    /** Stereo frames rendered through the loopback device so far. */
    var renderedFrames = 0L

    /** The context that was current during each render. */
    val renderContexts = mutableListOf<Long>()

    private val parts = AudioBackend(alc = alc, listener = listener, sources = sourceApi, efx = efx, buffers = buffers)

    /** The fake as an `AudioDevice`, with a loopback device when [loopbackSupported]. */
    val backend: AudioDevice = object : AudioDevice by parts {
        override fun isLoopbackSupported() = loopbackSupported
        override fun openLoopbackDevice() = if (loopbackSupported) LOOPBACK_DEVICE else 0L
        override fun createLoopbackContext(device: Long, sampleRate: Int) =
            if (device == LOOPBACK_DEVICE) LOOPBACK_CONTEXT else 0L

        /** Every sample is the sum of the playing sources' gains: a voice that plays is heard. */
        override fun renderSamples(device: Long, out: FloatArray, frames: Int) {
            val level = playing.sumOf { it.gain.toDouble() }.toFloat() * listenerGain
            out.fill(level, 0, frames * 2)
            renderedFrames += frames
            renderContexts += alc.currentContext()
        }
    }

    companion object {
        const val LOOPBACK_DEVICE = 11L
        const val LOOPBACK_CONTEXT = 12L
    }
}
