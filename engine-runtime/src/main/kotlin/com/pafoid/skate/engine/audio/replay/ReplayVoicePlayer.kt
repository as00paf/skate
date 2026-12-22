package com.pafoid.skate.engine.audio.replay

import com.pafoid.skate.engine.assets.data.SoundSource
import com.pafoid.skate.engine.assets.decode.PlatformDecoders
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.PcmStreamDecoder
import com.pafoid.skate.engine.audio.SoundImportSettings
import com.pafoid.skate.engine.audio.SoundImportSettingsCache
import com.pafoid.skate.engine.audio.StreamingPlayer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel

/**
 * Plays an [AudioReplayFrame] on [engine]: starts the voices that appear (at their recorded offset), stops the ones
 * that are gone and sets the recorded parameters on the rest. Every voice streams from its own decoder, so the clips
 * need no buffer on [engine]'s device (the loopback device of an export has none of the game's buffers).
 */
class ReplayVoicePlayer(
    private val engine: AudioEngine,
    private val logger: LoggerService? = null,
    private val decoders: (path: String, mono: Boolean) -> PcmStreamDecoder =
        { path, mono -> PlatformDecoders.audio.openStream(path, mono) },
    private val soundSettings: (String) -> SoundImportSettings = SoundImportSettingsCache()::get,
) : AutoCloseable {
    private val voices = HashMap<Int, Voice>()

    /** Voices that ended on their own: not started again until the time jumps ([sync] with `restart`). */
    private val ended = HashSet<Int>()
    private val failed = HashSet<String>()
    private var paused = false

    /** Voices playing now. */
    val activeCount: Int get() = voices.size

    /**
     * Plays [frame]. [speed] scales every pitch (slow motion sounds slower); [restart] after a seek or a jump starts
     * every voice again from its recorded offset.
     */
    fun sync(frame: AudioReplayFrame, speed: Float = 1f, restart: Boolean = false) {
        if (!engine.isInitialized) return
        engine.ensureContextCurrent()
        if (restart) {
            stopAll()
            ended.clear()
        }
        if (paused) resume()
        engine.applyListener(frame)
        voices.values.forEach { it.seen = false }
        for (i in 0 until frame.count) play(frame.voice(i), speed)
        voices.entries.filter { !it.value.seen }.forEach { release(it.key) }
    }

    private fun play(v: ReplayVoice, speed: Float) {
        if (v.id in ended) return
        val voice = voices[v.id] ?: start(v) ?: return
        voice.seen = true
        engine.applyVoice(voice, v, speed)
        if (advance(v, voice) && voice.stream.isFinished) {
            release(v.id)
            ended += v.id
        }
    }

    /** Holds every voice where it is (the replay is paused). */
    fun pause() {
        if (paused) return
        paused = true
        voices.values.forEach {
            it.source.pause()
            it.stream.paused = true
        }
    }

    private fun resume() {
        paused = false
        voices.values.forEach {
            it.stream.paused = false
            it.source.play()
        }
    }

    fun stopAll() {
        voices.keys.toList().forEach(::release)
        paused = false
    }

    override fun close() {
        if (engine.isInitialized) engine.ensureContextCurrent()
        stopAll()
        ended.clear()
    }

    /**
     * Starts or refills [voice]; false when its clip failed to decode (the voice is dropped). Any exception is caught:
     * a decoder can throw anything on a bad file, and one bad clip must not stop the rest of the replay.
     */
    @Suppress("TooGenericExceptionCaught")
    private fun advance(v: ReplayVoice, voice: Voice): Boolean = try {
        if (voice.started) {
            voice.stream.update()
        } else {
            voice.started = true
            voice.stream.start(voice.startFrame)
        }
        true
    } catch (e: Exception) {
        release(v.id)
        warnOnce(v.clip, "Stopped", e)
        false
    }

    private fun warnOnce(clip: String, what: String, e: Exception) {
        if (failed.add(clip)) logger?.log("ReplayVoicePlayer: $what '$clip' - ${e.message}", LogLevel.WARN)
    }

    /** Null when the clip cannot be opened; any exception is caught, as in [advance]. */
    @Suppress("TooGenericExceptionCaught")
    private fun start(v: ReplayVoice): Voice? {
        if (v.clip.isBlank() || v.clip in failed) return null
        val source = engine.createSource(looping = false, relative = v.relative)
        return try {
            val decoder = decoders(v.clip, !v.relative)
            val region = soundSettings(v.clip).loopFrames(decoder.sampleRate, null)
            val stream = StreamingPlayer(decoder, source.asStreamSink(), v.looping, loopRegion = region)
            Voice(source, stream, (v.offset * decoder.sampleRate).toLong()).also { voices[v.id] = it }
        } catch (e: Exception) {
            source.close()
            warnOnce(v.clip, "Cannot play", e)
            null
        }
    }

    private fun release(id: Int) {
        val voice = voices.remove(id) ?: return
        engine.effects.release(voice.source.sourceId)
        voice.source.stop()
        voice.stream.close()
        voice.source.close()
    }
}

private class Voice(val source: SoundSource, val stream: StreamingPlayer, val startFrame: Long) {
    var seen = false
    var started = false
}

private fun AudioEngine.applyListener(frame: AudioReplayFrame) {
    val p = frame.listenerPosition
    val f = frame.listenerForward
    val u = frame.listenerUp
    setListenerPosition(p.x, p.y, p.z)
    setListenerOrientation(floatArrayOf(f.x, f.y, f.z), floatArrayOf(u.x, u.y, u.z))
    setListenerVelocity(0f, 0f, 0f)
    effects.setReverb(frame.reverb)
}

private fun AudioEngine.applyVoice(voice: Voice, v: ReplayVoice, speed: Float) {
    voice.stream.looping = v.looping
    voice.source.setRelative(v.relative)
    voice.source.setPosition(v.position.x, v.position.y, v.position.z)
    voice.source.setVolume(v.gain)
    voice.source.setPitch(v.pitch * speed)
    effects.applySource(voice.source.sourceId, v.lowPass, v.send)
}
