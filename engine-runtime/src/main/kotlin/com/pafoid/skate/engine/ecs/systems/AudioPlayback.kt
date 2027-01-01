package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.data.SoundSource
import com.pafoid.skate.engine.audio.Al
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.StreamingPlayer
import com.pafoid.skate.engine.ecs.GameObject

internal class Playback(
    val clip: String,
    val source: SoundSource,
    val stream: StreamingPlayer?,
    val is3D: Boolean = true,
) : AutoCloseable {
    /** This play's id in replays; 0 until it is started. */
    var voiceId = 0
    var entity: GameObject? = null

    /** The static buffer's rate, to turn `AL_SAMPLE_OFFSET` into seconds; 0 when unknown or streamed. */
    var sampleRate = 0
    var bufferFrames = 0L

    /** Goes on when another scene loads. */
    var isKept = false

    fun hold() {
        source.pause()
        stream?.paused = true
    }

    fun resume() {
        source.play()
        stream?.paused = false
    }

    /** Seconds into the clip. */
    fun position(engine: AudioEngine): Double {
        val offset = engine.audioDevice.getSourceInt(source.sourceId, Al.SAMPLE_OFFSET)
        return when {
            stream != null -> stream.playedFrame(offset).toDouble() / stream.sampleRate
            sampleRate > 0 -> offset.toDouble() / sampleRate
            else -> 0.0
        }
    }

    override fun close() {
        source.stop()
        stream?.close()
        source.close()
    }
}

/**
 * The sounds a scene left playing for the next one. Each goes on as it was last heard until a source of the new scene
 * takes it over, or fades out once the new scene has run for [GRACE_SECONDS].
 */
internal class KeptVoices(private val engine: AudioEngine) {
    private class Kept(val playback: Playback, val gain: Float)

    private val kept = mutableListOf<Kept>()
    private var sceneSeconds = 0f
    private var idleFrames = 0

    val isEmpty: Boolean get() = kept.isEmpty()
    val playbacks: List<Playback> get() = kept.map { it.playback }

    fun add(playback: Playback) {
        playback.entity = null
        kept += Kept(playback, engine.sources.paramsOf(playback.source.sourceId)?.gain ?: 0f)
    }

    fun sceneChanged() {
        sceneSeconds = 0f
        idleFrames = 0
    }

    fun find(clips: List<String>, is3D: Boolean): Playback? =
        kept.firstOrNull { it.playback.clip in clips && it.playback.is3D == is3D }?.playback

    fun take(playback: Playback) {
        kept.removeAll { it.playback === playback }
    }

    /**
     * [refill] is false for a stream that broke. A scene is not running yet in the frame that loads it; one that still
     * is not in the next frame means Play has stopped.
     */
    fun update(running: Boolean, paused: Boolean, dt: Float, refill: (Playback) -> Boolean) {
        if (kept.isEmpty()) return
        if (!running && ++idleFrames > 1) return close()
        if (running && !paused) sceneSeconds += dt
        val fade = (1f - (sceneSeconds - GRACE_SECONDS) / FADE_SECONDS).coerceIn(0f, 1f)
        kept.toList().forEach {
            val playback = it.playback
            val alive = fade > 0f && refill(playback) && !(playback.stream?.isFinished ?: !playback.source.isPlaying())
            if (alive) {
                playback.source.setVolume(it.gain * fade)
            } else {
                take(playback)
                release(playback)
            }
        }
    }

    fun close() {
        kept.forEach { release(it.playback) }
        kept.clear()
    }

    private fun release(playback: Playback) {
        engine.effects.release(playback.source.sourceId)
        playback.close()
    }
}

private const val GRACE_SECONDS = 0.5f
private const val FADE_SECONDS = 1f
