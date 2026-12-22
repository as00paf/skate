package com.pafoid.skate.engine.audio.replay

import com.pafoid.skate.engine.audio.DEFAULT_MAX_VOICES
import com.pafoid.skate.engine.audio.ReverbParams
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.replay.ReplayBuffer
import com.pafoid.skate.engine.ecs.replay.ReplayEntities
import com.pafoid.skate.engine.ecs.replay.ReplayTrack
import org.joml.Vector3f

/**
 * The replay's audio: every recorded frame keeps the listener, the reverb and each playing voice (clip, source entity,
 * gain, pitch, position, filters and offset into the clip, so a music voice carries its stream position). Play, stop
 * and parameter events are all in it: a voice id appearing is a play, one disappearing a stop, and its fields between
 * two frames are its parameters.
 *
 * [apply] does not play anything: it fills [current] with what is heard at the replayed time, which a
 * [ReplayVoicePlayer] plays (the live `AudioSystem` in replay mode, or the offline mix of an export).
 * Storage is allocated once ([maxVoices] slots per frame); a clip path is stored once, as an index.
 */
class AudioReplayTrack(
    private val source: AudioReplaySource,
    val maxVoices: Int = DEFAULT_MAX_VOICES,
) : ReplayTrack {
    override val name: String get() = "audio"

    private var frames = 0
    private var entityIndex: (GameObject) -> Int = { -1 }

    private var listener = FloatArray(0)
    private var reverbOf = IntArray(0)
    private var countOf = IntArray(0)

    private var ids = IntArray(0)
    private var clipOf = IntArray(0)
    private var entityOf = IntArray(0)
    private var flags = ByteArray(0)
    private var params = FloatArray(0)
    private var offsets = DoubleArray(0)

    private val clips = ArrayList<String>()
    private val clipIndex = HashMap<String, Int>()
    private val reverbs = ArrayList<ReverbParams>()

    private val scratch = AudioReplayFrame(maxVoices)
    private val frameA = AudioReplayFrame(maxVoices)
    private val frameB = AudioReplayFrame(maxVoices)

    /** What is heard at the time [apply] was last called for: up to two frames' voices (ones ending and starting). */
    val current = AudioReplayFrame(maxVoices * 2)

    /** Incremented by every [apply]; a player compares it to know whether [current] changed. */
    var applied = 0L
        private set

    override val memoryBytes: Long
        get() = listener.size * 4L + reverbOf.size * 4L + countOf.size * 4L + ids.size * 4L + clipOf.size * 4L +
            entityOf.size * 4L + flags.size + params.size * 4L + offsets.size * 8L

    override fun allocate(frames: Int, entities: ReplayEntities) {
        this.frames = frames
        entityIndex = entities::indexOf
        val records = frames * maxVoices
        listener = FloatArray(frames * LISTENER_FLOATS)
        reverbOf = IntArray(frames)
        countOf = IntArray(frames)
        ids = IntArray(records)
        clipOf = IntArray(records)
        entityOf = IntArray(records)
        flags = ByteArray(records)
        params = FloatArray(records * VOICE_FLOATS)
        offsets = DoubleArray(records)
    }

    override fun capture(scene: Scene, frame: Long) {
        scratch.clear()
        source.captureAudio(scratch, entityIndex)
        write(slot(frame), scratch)
    }

    override fun apply(scene: Scene, a: Long, b: Long, alpha: Float) {
        load(a, b, scene.replay?.buffer)
        mix(frameA, frameB, frameA.time + (frameB.time - frameA.time) * alpha, current)
        applied++
    }

    /**
     * Fills [current] for [time] seconds of [buffer] (this track's buffer) without the scene being in replay mode:
     * the export's audio pass, which needs no other track. False when the buffer is empty.
     */
    fun applyAt(buffer: ReplayBuffer, time: Double): Boolean {
        val a = buffer.frameAt(time)
        if (a < 0) return false
        load(a, if (a < buffer.lastFrame) a + 1 else a, buffer)
        mix(frameA, frameB, time, current)
        applied++
        return true
    }

    private fun load(a: Long, b: Long, buffer: ReplayBuffer?) {
        read(slot(a), frameA)
        frameA.time = buffer?.timeOf(a) ?: 0.0
        read(slot(b), frameB)
        frameB.time = buffer?.timeOf(b) ?: 0.0
    }

    override fun clear() {
        countOf.fill(0)
        current.clear()
    }

    private fun slot(frame: Long): Int = (frame % frames).toInt()

    private fun write(slot: Int, frame: AudioReplayFrame) {
        val l = slot * LISTENER_FLOATS
        val pos = frame.listenerPosition
        val fwd = frame.listenerForward
        val up = frame.listenerUp
        listener[l] = pos.x
        listener[l + 1] = pos.y
        listener[l + 2] = pos.z
        listener[l + 3] = fwd.x
        listener[l + 4] = fwd.y
        listener[l + 5] = fwd.z
        listener[l + 6] = up.x
        listener[l + 7] = up.y
        listener[l + 8] = up.z
        reverbOf[slot] = frame.reverb?.let(::reverbIndex) ?: -1
        countOf[slot] = frame.count
        for (i in 0 until frame.count) {
            val v = frame.voice(i)
            val r = slot * maxVoices + i
            ids[r] = v.id
            clipOf[r] = clipIndex.getOrPut(v.clip) { clips.add(v.clip); clips.size - 1 }
            entityOf[r] = v.entity
            flags[r] = ((if (v.looping) LOOPING else 0) or (if (v.relative) RELATIVE else 0)).toByte()
            val p = r * VOICE_FLOATS
            params[p] = v.position.x
            params[p + 1] = v.position.y
            params[p + 2] = v.position.z
            params[p + 3] = v.gain
            params[p + 4] = v.pitch
            params[p + 5] = v.lowPass
            params[p + 6] = v.send
            offsets[r] = v.offset
        }
    }

    private fun read(slot: Int, out: AudioReplayFrame) {
        out.clear()
        val l = slot * LISTENER_FLOATS
        out.listenerPosition.set(listener[l], listener[l + 1], listener[l + 2])
        out.listenerForward.set(listener[l + 3], listener[l + 4], listener[l + 5])
        out.listenerUp.set(listener[l + 6], listener[l + 7], listener[l + 8])
        out.reverb = reverbOf[slot].takeIf { it >= 0 }?.let { reverbs[it] }
        for (i in 0 until countOf[slot]) {
            val v = out.add() ?: break
            val r = slot * maxVoices + i
            v.id = ids[r]
            v.clip = clips[clipOf[r]]
            v.entity = entityOf[r]
            v.looping = flags[r].toInt() and LOOPING != 0
            v.relative = flags[r].toInt() and RELATIVE != 0
            val p = r * VOICE_FLOATS
            v.position.set(params[p], params[p + 1], params[p + 2])
            v.gain = params[p + 3]
            v.pitch = params[p + 4]
            v.lowPass = params[p + 5]
            v.send = params[p + 6]
            v.offset = offsets[r]
        }
    }

    private fun reverbIndex(params: ReverbParams): Int {
        val known = reverbs.indexOf(params)
        if (known >= 0) return known
        reverbs.add(params)
        return reverbs.size - 1
    }

    internal companion object {
        const val LISTENER_FLOATS = 9
        const val VOICE_FLOATS = 7
        const val LOOPING = 1
        const val RELATIVE = 2

        /**
         * What is heard at [t] seconds, between frames [a] and [b] (at their [AudioReplayFrame.time]s): the listener
         * in between, every voice of [a] (blended toward [b] when it still plays there), and every voice of [b] that
         * has already started at [t]. A voice's offset moves on with the time, at its pitch.
         */
        fun mix(a: AudioReplayFrame, b: AudioReplayFrame, t: Double, out: AudioReplayFrame) {
            out.clear()
            out.time = t
            val span = b.time - a.time
            val alpha = if (span > 0.0) ((t - a.time) / span).coerceIn(0.0, 1.0) else 0.0
            val f = alpha.toFloat()
            out.listenerPosition.set(a.listenerPosition).lerp(b.listenerPosition, f)
            out.listenerForward.set(a.listenerForward).lerp(b.listenerForward, f).normalizeSafe(a.listenerForward)
            out.listenerUp.set(a.listenerUp).lerp(b.listenerUp, f).normalizeSafe(a.listenerUp)
            out.reverb = if (alpha < 0.5) a.reverb else b.reverb
            for (i in 0 until a.count) {
                val va = a.voice(i)
                val v = out.add()?.set(va) ?: return
                val vb = b.find(va.id)
                v.offset = if (vb != null && vb.offset >= va.offset) {
                    va.offset + (vb.offset - va.offset) * alpha
                } else {
                    va.offset + (t - a.time) * va.pitch
                }
                if (vb != null) blend(v, vb, f)
            }
            for (i in 0 until b.count) {
                val vb = b.voice(i)
                val offset = vb.offset - (b.time - t) * vb.pitch
                val started = a.find(vb.id) == null && (offset >= 0.0 || alpha >= 1.0)
                if (started) out.add()?.set(vb)?.offset = offset.coerceAtLeast(0.0)
            }
        }

        private fun blend(v: ReplayVoice, toward: ReplayVoice, alpha: Float) {
            v.position.lerp(toward.position, alpha)
            v.gain = lerp(v.gain, toward.gain, alpha)
            v.pitch = lerp(v.pitch, toward.pitch, alpha)
            v.lowPass = lerp(v.lowPass, toward.lowPass, alpha)
            v.send = lerp(v.send, toward.send, alpha)
        }

        private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

        private fun Vector3f.normalizeSafe(fallback: Vector3f): Vector3f =
            if (lengthSquared() > 1e-8f) normalize() else set(fallback)
    }
}
