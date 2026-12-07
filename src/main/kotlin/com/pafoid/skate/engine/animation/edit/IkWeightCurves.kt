package com.pafoid.skate.engine.animation.edit

import com.pafoid.skate.engine.assets.data.models.animations.AnimationSampler
import com.pafoid.skate.engine.assets.data.models.animations.InterpolationType
import kotlinx.serialization.Serializable
import kotlin.math.abs

/**
 * IK weight over a clip for one `IkSetup` chain, by chain name (ANI-28 §4.2, ANI-32): 0 lets the animation play, 1 hands
 * the limb to IK. At runtime it multiplies the chain's `IkSetup` weight and the controller state's IK weight. Before
 * the first key and after the last the curve holds its end values. With [smooth] the curve eases in and out of every
 * key (zero slope); otherwise it is linear between keys.
 */
@Serializable
data class SkIkCurve(
    val chain: String,
    val smooth: Boolean = false,
    val keys: List<SkWeightKey> = emptyList(),
) {
    /** Runtime sampler (one value per key), or null without keys. */
    fun toSampler(): AnimationSampler? {
        if (keys.isEmpty()) return null
        val times = FloatArray(keys.size) { keys[it].time }
        return if (smooth) {
            // Cubic Hermite with zero tangents: [in, value, out] per key.
            AnimationSampler(times, FloatArray(keys.size * 3) { if (it % 3 == 1) keys[it / 3].weight else 0f }, InterpolationType.CUBIC_SPLINE, 1)
        } else {
            AnimationSampler(times, FloatArray(keys.size) { keys[it].weight }, InterpolationType.LINEAR, 1)
        }
    }

    /** Weight at [time] seconds (1 without keys: no curve, no change). */
    fun sample(time: Float): Float = toSampler()?.let { sampleWeight(it, time) } ?: 1f
}

/** One key of an [SkIkCurve]: [weight] in [0, 1] at [time] seconds. */
@Serializable
data class SkWeightKey(val time: Float, val weight: Float)

/** Samples a one-value weight sampler at [time], clamped to [0, 1]. */
fun sampleWeight(sampler: AnimationSampler, time: Float): Float {
    val out = FloatArray(1)
    sampler.sample(time, out)
    return out[0].coerceIn(0f, 1f)
}

/** Pure edits of a clip's IK weight curves (Animation editor, ANI-32). Every function returns a new clip. */
object IkCurveEditing {
    private const val EPS = KeyEditing.TIME_EPSILON

    /**
     * Adds a curve for [chain] with one key at [time] (weight 1), so it shows and does something right away. Returns
     * the clip unchanged when the name is blank or already has a curve.
     */
    fun addCurve(clip: SkClip, chain: String, time: Float = 0f): SkClip {
        val name = chain.trim()
        if (name.isEmpty() || clip.ikCurve(name) != null) return clip
        return clip.copy(ikCurves = clip.ikCurves + SkIkCurve(name, keys = listOf(SkWeightKey(time.coerceIn(0f, clip.duration), 1f))))
    }

    fun removeCurve(clip: SkClip, chain: String): SkClip = clip.copy(ikCurves = clip.ikCurves.filter { it.chain != chain })

    /** Renames a curve; unchanged when [to] is blank or taken by another curve. */
    fun renameCurve(clip: SkClip, from: String, to: String): SkClip {
        val name = to.trim()
        if (name.isEmpty() || name == from || clip.ikCurve(name) != null) return clip
        return clip.mapIkCurve(from) { it.copy(chain = name) }
    }

    fun setSmooth(clip: SkClip, chain: String, smooth: Boolean): SkClip = clip.mapIkCurve(chain) { it.copy(smooth = smooth) }

    /** Sets the key at [time] (adds one, or replaces the key already there). Time and weight are clamped. */
    fun setKey(clip: SkClip, chain: String, time: Float, weight: Float): SkClip = clip.mapIkCurve(chain) { c ->
        val key = SkWeightKey(time.coerceIn(0f, clip.duration), weight.coerceIn(0f, 1f))
        c.copy(keys = (c.keys.filter { abs(it.time - key.time) > EPS } + key).sortedBy { it.time })
    }

    /** Moves the key at [from] to [time] with [weight]; a key it lands on is replaced. Unchanged when there is no key at [from]. */
    fun moveKey(clip: SkClip, chain: String, from: Float, time: Float, weight: Float): SkClip {
        val curve = clip.ikCurve(chain) ?: return clip
        if (curve.keys.none { abs(it.time - from) <= EPS }) return clip
        return setKey(removeKey(clip, chain, from), chain, time, weight)
    }

    fun removeKey(clip: SkClip, chain: String, time: Float): SkClip =
        clip.mapIkCurve(chain) { c -> c.copy(keys = c.keys.filter { abs(it.time - time) > EPS }) }

    /** Stretches key times by [factor] (clip retime). */
    fun retime(curves: List<SkIkCurve>, factor: Float): List<SkIkCurve> =
        curves.map { c -> c.copy(keys = c.keys.map { it.copy(time = it.time * factor) }) }

    /** Drops keys past [duration] (clip trimmed or extended without moving keys). */
    fun cutAfter(curves: List<SkIkCurve>, duration: Float): List<SkIkCurve> =
        curves.map { c -> c.copy(keys = c.keys.filter { it.time <= duration + EPS }) }

    /** Keeps [a, b] and moves it to 0, with keys at both cut points holding the weight played there. */
    fun trim(curves: List<SkIkCurve>, a: Float, b: Float): List<SkIkCurve> = curves.map { c ->
        if (c.keys.isEmpty()) return@map c
        val edges = listOf(a, b).filter { e -> c.keys.none { abs(it.time - e) <= EPS } }.map { SkWeightKey(it, c.sample(it)) }
        val keys = (c.keys + edges).sortedBy { it.time }
            .filter { it.time >= a - EPS && it.time <= b + EPS }
            .map { it.copy(time = (it.time - a).coerceIn(0f, b - a)) }
        c.copy(keys = keys)
    }
}
