package com.pafoid.skate.engine.animation.edit

import com.pafoid.skate.engine.assets.data.models.animations.AnimationSampler
import com.pafoid.skate.engine.assets.data.models.animations.InterpolationType
import kotlinx.serialization.Serializable
import kotlin.math.abs

/**
 * 0 lets the animation play, 1 hands the limb to IK. Multiplies the chain's `IkSetup` weight and the controller
 * state's IK weight. The curve holds its end values; with [smooth] it eases in and out of every key.
 */
@Serializable
data class SkIkCurve(
    val chain: String,
    val smooth: Boolean = false,
    val keys: List<SkWeightKey> = emptyList(),
) {
    /** Null without keys. */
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

    /** 1 without keys: no curve, no change. */
    fun sample(time: Float): Float = toSampler()?.let { sampleWeight(it, time) } ?: 1f
}

@Serializable
data class SkWeightKey(val time: Float, val weight: Float)

/** Clamped to [0, 1]. */
fun sampleWeight(sampler: AnimationSampler, time: Float): Float {
    val out = FloatArray(1)
    sampler.sample(time, out)
    return out[0].coerceIn(0f, 1f)
}

/** Every function returns a new clip. */
object IkCurveEditing {
    private const val EPS = KeyEditing.TIME_EPSILON

    /** One key at weight 1, so it does something right away. Unchanged when the name is blank or taken. */
    fun addCurve(clip: SkClip, chain: String, time: Float = 0f): SkClip {
        val name = chain.trim()
        if (name.isEmpty() || clip.ikCurve(name) != null) return clip
        return clip.copy(ikCurves = clip.ikCurves + SkIkCurve(name, keys = listOf(SkWeightKey(time.coerceIn(0f, clip.duration), 1f))))
    }

    fun removeCurve(clip: SkClip, chain: String): SkClip = clip.copy(ikCurves = clip.ikCurves.filter { it.chain != chain })

    /** Unchanged when [to] is blank or taken. */
    fun renameCurve(clip: SkClip, from: String, to: String): SkClip {
        val name = to.trim()
        if (name.isEmpty() || name == from || clip.ikCurve(name) != null) return clip
        return clip.mapIkCurve(from) { it.copy(chain = name) }
    }

    fun setSmooth(clip: SkClip, chain: String, smooth: Boolean): SkClip = clip.mapIkCurve(chain) { it.copy(smooth = smooth) }

    /** Replaces a key already at [time]. Time and weight are clamped. */
    fun setKey(clip: SkClip, chain: String, time: Float, weight: Float): SkClip = clip.mapIkCurve(chain) { c ->
        val key = SkWeightKey(time.coerceIn(0f, clip.duration), weight.coerceIn(0f, 1f))
        c.copy(keys = (c.keys.filter { abs(it.time - key.time) > EPS } + key).sortedBy { it.time })
    }

    /** A key it lands on is replaced. Unchanged when there is no key at [from]. */
    fun moveKey(clip: SkClip, chain: String, from: Float, time: Float, weight: Float): SkClip {
        val curve = clip.ikCurve(chain) ?: return clip
        if (curve.keys.none { abs(it.time - from) <= EPS }) return clip
        return setKey(removeKey(clip, chain, from), chain, time, weight)
    }

    fun removeKey(clip: SkClip, chain: String, time: Float): SkClip =
        clip.mapIkCurve(chain) { c -> c.copy(keys = c.keys.filter { abs(it.time - time) > EPS }) }

    fun retime(curves: List<SkIkCurve>, factor: Float): List<SkIkCurve> =
        curves.map { c -> c.copy(keys = c.keys.map { it.copy(time = it.time * factor) }) }

    fun cutAfter(curves: List<SkIkCurve>, duration: Float): List<SkIkCurve> =
        curves.map { c -> c.copy(keys = c.keys.filter { it.time <= duration + EPS }) }

    /** Keys at both cut points hold the weight played there. */
    fun trim(curves: List<SkIkCurve>, a: Float, b: Float): List<SkIkCurve> = curves.map { c ->
        if (c.keys.isEmpty()) return@map c
        val edges = listOf(a, b).filter { e -> c.keys.none { abs(it.time - e) <= EPS } }.map { SkWeightKey(it, c.sample(it)) }
        val keys = (c.keys + edges).sortedBy { it.time }
            .filter { it.time >= a - EPS && it.time <= b + EPS }
            .map { it.copy(time = (it.time - a).coerceIn(0f, b - a)) }
        c.copy(keys = keys)
    }
}
