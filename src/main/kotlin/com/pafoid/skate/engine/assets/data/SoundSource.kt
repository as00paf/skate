package com.pafoid.skate.engine.assets.data

import com.pafoid.skate.engine.audio.Al
import com.pafoid.skate.engine.audio.AudioDevices
import com.pafoid.skate.engine.audio.StreamSink

/** The source and streamed-buffer calls of an `AudioDevice`, used by [SoundSource]. */
interface SourceApi {
    fun genSource(): Int
    fun deleteSource(id: Int)
    fun sourceInt(id: Int, param: Int, value: Int)
    fun sourceFloat(id: Int, param: Int, value: Float)
    fun source3f(id: Int, param: Int, x: Float, y: Float, z: Float)
    fun getSourceInt(id: Int, param: Int): Int
    fun play(id: Int)
    fun pause(id: Int)
    fun stop(id: Int)
    fun genBuffer(): Int
    fun deleteBuffer(id: Int)
    fun bufferData(id: Int, stereo: Boolean, pcm: ShortArray, sampleRate: Int)
    fun queueBuffer(source: Int, buffer: Int)
    fun unqueueBuffer(source: Int): Int
}

/** One OpenAL source. [close] is idempotent; after it, every other call is a no-op. */
class SoundSource(
    isLooping: Boolean,
    isRelative: Boolean,
    private val api: SourceApi = AudioDevices.default
) : AutoCloseable {

    var sourceId: Int = -1
        private set

    val isClosed: Boolean get() = sourceId == -1

    init {
        sourceId = api.genSource()
        setLooping(isLooping)
        setRelative(isRelative)
        setVolume(1.0f)
    }

    fun setBuffer(bufferId: Int) {
        if (isClosed) return
        stop()
        api.sourceInt(sourceId, Al.BUFFER, bufferId)
    }

    fun setPosition(x: Float, y: Float, z: Float) {
        if (!isClosed) api.source3f(sourceId, Al.POSITION, x, y, z)
    }

    fun setVelocity(x: Float, y: Float, z: Float) {
        if (!isClosed) api.source3f(sourceId, Al.VELOCITY, x, y, z)
    }

    fun setVolume(volume: Float) {
        if (!isClosed) api.sourceFloat(sourceId, Al.GAIN, volume)
    }

    fun setPitch(pitch: Float) {
        if (!isClosed) api.sourceFloat(sourceId, Al.PITCH, pitch.coerceIn(0.01f, 8f))
    }

    fun setLooping(loop: Boolean) {
        if (!isClosed) api.sourceInt(sourceId, Al.LOOPING, if (loop) Al.TRUE else Al.FALSE)
    }

    fun setRelative(relative: Boolean) {
        if (!isClosed) api.sourceInt(sourceId, Al.SOURCE_RELATIVE, if (relative) Al.TRUE else Al.FALSE)
    }

    fun play() {
        if (!isClosed && api.getSourceInt(sourceId, Al.SOURCE_STATE) != Al.PLAYING) api.play(sourceId)
    }

    fun stop() {
        if (!isClosed) api.stop(sourceId)
    }

    fun pause() {
        if (!isClosed && isPlaying()) api.pause(sourceId)
    }

    fun isPlaying(): Boolean = !isClosed && api.getSourceInt(sourceId, Al.SOURCE_STATE) == Al.PLAYING

    /**
     * Detaches any static buffer and returns a sink that streams PCM through this source.
     * The sink's buffers are owned by the caller (see StreamingPlayer.close).
     */
    fun asStreamSink(): StreamSink {
        stop()
        if (!isClosed) api.sourceInt(sourceId, Al.BUFFER, 0)
        return object : StreamSink {
            override fun createBuffers(count: Int) = IntArray(count) { api.genBuffer() }
            override fun deleteBuffers(ids: IntArray) = ids.forEach { api.deleteBuffer(it) }
            override fun upload(bufferId: Int, pcm: ShortArray, sampleCount: Int, channels: Int, sampleRate: Int) =
                api.bufferData(bufferId, channels != 1, pcm.copyOf(sampleCount), sampleRate)

            override fun queue(bufferId: Int) {
                if (!isClosed) api.queueBuffer(sourceId, bufferId)
            }

            override fun unqueueProcessed(): IntArray {
                if (isClosed) return IntArray(0)
                // After close/stop every queued buffer counts as processed.
                val n = api.getSourceInt(sourceId, Al.BUFFERS_PROCESSED)
                return IntArray(n) { api.unqueueBuffer(sourceId) }
            }

            override fun queuedCount() = if (isClosed) 0 else api.getSourceInt(sourceId, Al.BUFFERS_QUEUED)
            override fun isStopped() = !isClosed && api.getSourceInt(sourceId, Al.SOURCE_STATE) == Al.STOPPED
            override fun play() {
                if (!isClosed) api.play(sourceId)
            }
        }
    }

    override fun close() {
        if (isClosed) return
        val id = sourceId
        sourceId = -1
        api.stop(id)
        api.sourceInt(id, Al.BUFFER, 0)
        api.deleteSource(id)
    }
}
