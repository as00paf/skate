package com.pafoid.skate.engine.input

import kotlin.math.PI
import kotlin.math.cos

const val RUMBLE_PULSE_PERIOD = 0.2f
const val RUMBLE_HEARTBEAT_PERIOD = 0.8f
private const val RUMBLE_BEAT = 0.1f
const val RUMBLE_WAVE_PERIOD = 0.6f

/** Sends motor speeds (0..1) to a device. GLFW has no haptics API, so a backend must come from elsewhere. */
interface RumbleBackend {
    val supported: Boolean
    fun setRumble(pad: Int, strong: Float, weak: Float)
}

object NoOpRumbleBackend : RumbleBackend {
    override val supported = false
    override fun setRumble(pad: Int, strong: Float, weak: Float) = Unit
}

/** How an effect's strength changes over its duration; [envelope] scales both motors. */
enum class RumblePattern {
    /** Full strength for the whole duration. */
    CONSTANT,

    /** On/off every [RUMBLE_PULSE_PERIOD] / 2 seconds. */
    PULSE,

    /** Linear 0 → 1 over the duration. */
    RAMP_UP,

    /** Linear 1 → 0 over the duration. */
    RAMP_DOWN,

    /** Two short beats per [RUMBLE_HEARTBEAT_PERIOD]. */
    HEARTBEAT,

    /** Smooth sine swell between 0 and 1, period [RUMBLE_WAVE_PERIOD]. */
    WAVE;

    /** Strength multiplier (0..1) at [elapsed] seconds into an effect of [duration] seconds. Pure. */
    fun envelope(elapsed: Float, duration: Float): Float {
        if (duration <= 0f || elapsed < 0f || elapsed >= duration) return 0f
        return when (this) {
            CONSTANT -> 1f
            PULSE -> if (elapsed % RUMBLE_PULSE_PERIOD < RUMBLE_PULSE_PERIOD / 2f) 1f else 0f
            RAMP_UP -> (elapsed / duration).coerceIn(0f, 1f)
            RAMP_DOWN -> (1f - elapsed / duration).coerceIn(0f, 1f)
            HEARTBEAT -> {
                val t = elapsed % RUMBLE_HEARTBEAT_PERIOD
                if (t < RUMBLE_BEAT || (t >= 2f * RUMBLE_BEAT && t < 3f * RUMBLE_BEAT)) 1f else 0f
            }
            WAVE -> (0.5f - 0.5f * cos(2.0 * PI * elapsed / RUMBLE_WAVE_PERIOD).toFloat()).coerceIn(0f, 1f)
        }
    }
}

/** Timed rumble effects per pad on top of a [RumbleBackend]; call [update] once per frame. */
class RumbleManager(var backend: RumbleBackend = NoOpRumbleBackend, private val maxPads: Int = 16) {
    private class Effect(val strong: Float, val weak: Float, val duration: Float, val pattern: RumblePattern) {
        var elapsed = 0f
    }

    private val effects = arrayOfNulls<Effect>(maxPads)
    private val sent = Array(maxPads) { floatArrayOf(0f, 0f) }

    val supported: Boolean get() = backend.supported

    /** Starts (or replaces) the effect on [pad]. A non-positive [duration] is ignored. */
    fun play(pad: Int, strong: Float, weak: Float = strong, duration: Float = 0.2f, pattern: RumblePattern = RumblePattern.CONSTANT) {
        if (pad !in effects.indices || duration <= 0f) return
        effects[pad] = Effect(strong.coerceIn(0f, 1f), weak.coerceIn(0f, 1f), duration, pattern)
        flush(pad)
    }

    /** Plays [profile] (clamped) on [pad]. */
    fun play(pad: Int, profile: RumbleProfile) {
        val p = profile.clamped()
        play(pad, p.strong, p.weak, p.duration, p.pattern)
    }

    fun stop(pad: Int) {
        if (pad in effects.indices) effects[pad] = null
        flush(pad)
    }

    fun stopAll() = effects.indices.forEach(::stop)

    /** True while an effect runs on [pad]. */
    fun isPlaying(pad: Int): Boolean = effects.getOrNull(pad) != null

    /** Fraction (0..1) of the running effect on [pad] already played, or 0 when idle. */
    fun progress(pad: Int): Float = effects.getOrNull(pad)?.let { (it.elapsed / it.duration).coerceIn(0f, 1f) } ?: 0f

    /** Motor speeds last sent to [pad] as `(strong, weak)`; also kept when the backend is unsupported, for previews. */
    fun output(pad: Int): Pair<Float, Float> = sent.getOrNull(pad)?.let { it[0] to it[1] } ?: (0f to 0f)

    fun update(dt: Float) {
        for (pad in effects.indices) {
            val e = effects[pad]
            if (e != null) {
                e.elapsed += dt
                if (e.elapsed >= e.duration) effects[pad] = null
            }
            flush(pad)
        }
    }

    /** Sends only changes, so an idle backend is never called. */
    private fun flush(pad: Int) {
        if (pad !in sent.indices) return
        val e = effects[pad]
        val k = e?.pattern?.envelope(e.elapsed, e.duration) ?: 0f
        val strong = (e?.strong ?: 0f) * k
        val weak = (e?.weak ?: 0f) * k
        if (sent[pad][0] == strong && sent[pad][1] == weak) return
        sent[pad][0] = strong; sent[pad][1] = weak
        backend.setRumble(pad, strong, weak)
    }
}
