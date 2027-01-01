package com.pafoid.skate.engine.animation.graph

import com.pafoid.skate.engine.animation.ClipMark
import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.RootDelta
import com.pafoid.skate.engine.animation.RootMotion
import com.pafoid.skate.engine.animation.RootMotionSettings
import com.pafoid.skate.engine.animation.RootTrack
import com.pafoid.skate.engine.animation.WarpWindow
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationSampler
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import kotlin.math.nextDown

/** Implementations must not touch GL. */
interface Motion {
    /** Seconds at speed 1. */
    fun duration(params: AnimParameters): Float
    fun evaluate(params: AnimParameters, normalizedTime: Float, out: Pose)

    /** Null when this motion has no curve for [chain]: its weight is then unchanged. */
    fun ikWeight(chain: String, params: AnimParameters, normalizedTime: Float): Float? = null

    val ikCurveChains: Set<String> get() = emptySet()

    /** False when this motion does not move the mount; [out] is then unchanged. */
    fun mountPose(params: AnimParameters, normalizedTime: Float, out: MountPose): Boolean = false

    /** Normalized times, unrolled when [loop]: 1.5 is half way through the second cycle. */
    fun rootMotion(params: AnimParameters, from: Float, to: Float, loop: Boolean, root: RootBone, settings: RootMotionSettings, out: RootDelta): RootDelta =
        out.clear()

    /** Clip seconds; blend trees have none. */
    val warpWindows: List<WarpWindow> get() = emptyList()

    /** A blend tree has those that all its clips have at the same time. */
    val marks: List<ClipMark> get() = emptyList()
}

/** False when no child of weight moves the mount; one that does not leaves it to the others. */
internal fun blendMountPoses(
    params: AnimParameters, normalizedTime: Float, children: List<Motion>, weights: FloatArray, out: MountPose,
): Boolean {
    val before = MountPose()
    var total = 0f
    for ((i, child) in children.withIndex()) {
        before.set(out)
        if (weights[i] <= 0f || !child.mountPose(params, normalizedTime, out)) continue
        val sum = total + weights[i]
        out.crossfade(before, if (total > 0f) 1f else 0f, 1f, weights[i] / sum)
        total = sum
    }
    return total > 0f
}

/** [weights] are normalized by their sum. */
internal fun blendRootMotion(
    params: AnimParameters, from: Float, to: Float, loop: Boolean, root: RootBone, settings: RootMotionSettings,
    children: List<Motion>, weights: FloatArray, out: RootDelta,
): RootDelta {
    out.clear()
    val total = weights.sum()
    if (total <= 0f) return out
    val part = RootDelta()
    for ((i, m) in children.withIndex()) {
        if (weights[i] <= 0f) continue
        out.addScaled(m.rootMotion(params, from, to, loop, root, settings, part), weights[i] / total)
    }
    return out
}

/** A child without a curve counts as 1. Null when no child has one. */
internal fun blendIkWeights(chain: String, params: AnimParameters, normalizedTime: Float, children: List<Motion>, weights: FloatArray): Float? {
    var any = false
    var sum = 0f
    var total = 0f
    for ((i, m) in children.withIndex()) {
        val w = weights[i]
        if (w <= 0f) continue
        val v = m.ikWeight(chain, params, normalizedTime)
        if (v != null) any = true
        sum += w * (v ?: 1f)
        total += w
    }
    return if (any && total > 0f) sum / total else null
}

fun interface ClipSource {
    fun sample(time: Float, out: Pose)
}

@Suppress("LongParameterList")
class ClipMotion(
    val name: String,
    private val clipDuration: Float,
    /** Sampled at clip time in seconds. */
    private val ikWeights: Map<String, AnimationSampler> = emptyMap(),
    private val rootTracks: ((String) -> RootTrack?)? = null,
    override val warpWindows: List<WarpWindow> = emptyList(),
    /** Sampled at clip time in seconds. */
    private val mountTrack: ((Float, MountPose) -> Unit)? = null,
    override val marks: List<ClipMark> = emptyList(),
    private val source: ClipSource,
) : Motion {
    private val tracks = HashMap<String, RootTrack?>()

    override fun rootMotion(params: AnimParameters, from: Float, to: Float, loop: Boolean, root: RootBone, settings: RootMotionSettings, out: RootDelta): RootDelta {
        val track = rootTracks?.let { f -> tracks.getOrPut(root.name) { f(root.name) } } ?: return out.clear()
        return RootMotion.extract(track, root, settings, from * clipDuration, to * clipDuration, loop, out)
    }

    override fun duration(params: AnimParameters) = clipDuration
    override fun evaluate(params: AnimParameters, normalizedTime: Float, out: Pose) {
        source.sample(normalizedTime.coerceIn(0f, 1f) * clipDuration, out)
    }

    override fun mountPose(params: AnimParameters, normalizedTime: Float, out: MountPose): Boolean {
        val track = mountTrack ?: return false
        track(normalizedTime.coerceIn(0f, 1f) * clipDuration, out)
        return true
    }

    override val ikCurveChains: Set<String> get() = ikWeights.keys

    override fun ikWeight(chain: String, params: AnimParameters, normalizedTime: Float): Float? {
        val sampler = ikWeights[chain] ?: return null
        val out = FloatArray(1)
        sampler.sample(normalizedTime.coerceIn(0f, 1f) * clipDuration, out)
        return out[0].coerceIn(0f, 1f)
    }

    companion object {
        /** Held at its end it shows its last pose: the clip itself starts over when asked for its full length. */
        fun of(animation: Animation, skeleton: Skeleton) = ClipMotion(
            animation.name, animation.duration, animation.ikWeights, { RootTrack.of(animation, it) },
            animation.warpWindows, mountTrackOf(animation), animation.marks,
        ) { time, out ->
            animation.update(if (time < animation.duration) time else animation.duration.nextDown(), skeleton)
            out.setBones(skeleton)
        }
    }
}

private fun sharedMarks(motions: List<Motion>): List<ClipMark> =
    motions.map { it.marks }.reduce { shared, marks -> shared.filter { it in marks } }

/** The adjacent pair of children around [parameter] is blended. */
class BlendTree1D(
    val parameter: String,
    children: List<Pair<Float, Motion>>,
) : Motion {
    private val children = children.sortedBy { it.first }

    init { require(children.isNotEmpty()) { "BlendTree1D needs at least one child" } }

    /** (lowerIndex, upperIndex, weightOfUpper). */
    internal fun select(value: Float): Triple<Int, Int, Float> = BlendWeights.select1D(thresholds, value)

    private val thresholds = this.children.map { it.first }
    override val marks: List<ClipMark> = sharedMarks(this.children.map { it.second })
    private val scratch = ScratchPose()

    override fun duration(params: AnimParameters): Float {
        val (lo, hi, w) = select(params.getFloat(parameter))
        val a = children[lo].second.duration(params)
        return a + (children[hi].second.duration(params) - a) * w
    }

    override fun evaluate(params: AnimParameters, normalizedTime: Float, out: Pose) {
        val (lo, hi, w) = select(params.getFloat(parameter))
        children[lo].second.evaluate(params, normalizedTime, out)
        if (lo == hi || w <= 0f) return
        val tmp = scratch.of(out.boneCount)
        children[hi].second.evaluate(params, normalizedTime, tmp)
        blendPoses(out, tmp, w, out)
    }

    override val ikCurveChains: Set<String> by lazy { this.children.flatMapTo(HashSet()) { it.second.ikCurveChains } }

    override fun ikWeight(chain: String, params: AnimParameters, normalizedTime: Float): Float? {
        val (lo, hi, w) = select(params.getFloat(parameter))
        if (lo == hi || w <= 0f) return children[lo].second.ikWeight(chain, params, normalizedTime)
        return blendIkWeights(chain, params, normalizedTime, listOf(children[lo].second, children[hi].second), floatArrayOf(1f - w, w))
    }

    override fun mountPose(params: AnimParameters, normalizedTime: Float, out: MountPose): Boolean {
        val (lo, hi, w) = select(params.getFloat(parameter))
        val near = listOf(children[lo].second, children[hi].second)
        return blendMountPoses(params, normalizedTime, near, floatArrayOf(1f - w, w), out)
    }

    override fun rootMotion(params: AnimParameters, from: Float, to: Float, loop: Boolean, root: RootBone, settings: RootMotionSettings, out: RootDelta): RootDelta {
        val (lo, hi, w) = select(params.getFloat(parameter))
        if (lo == hi || w <= 0f) return children[lo].second.rootMotion(params, from, to, loop, root, settings, out)
        return blendRootMotion(params, from, to, loop, root, settings, listOf(children[lo].second, children[hi].second), floatArrayOf(1f - w, w), out)
    }
}

/** Normalized inverse-distance weights. */
class BlendTree2D(
    val parameterX: String,
    val parameterY: String,
    private val children: List<Triple<Float, Float, Motion>>,
) : Motion {
    init { require(children.isNotEmpty()) { "BlendTree2D needs at least one child" } }

    private val xs = FloatArray(children.size) { children[it].first }
    private val ys = FloatArray(children.size) { children[it].second }
    private val scratch = ScratchPose()

    internal fun weights(x: Float, y: Float): FloatArray = BlendWeights.blend2D(xs, ys, x, y)

    override fun duration(params: AnimParameters): Float {
        val w = weights(params.getFloat(parameterX), params.getFloat(parameterY))
        return children.indices.sumOf { (w[it] * children[it].third.duration(params)).toDouble() }.toFloat()
    }

    override fun evaluate(params: AnimParameters, normalizedTime: Float, out: Pose) {
        val w = weights(params.getFloat(parameterX), params.getFloat(parameterY))
        var acc = 0f
        var first = true
        val tmp = scratch.of(out.boneCount)
        for ((i, c) in children.withIndex()) {
            if (w[i] <= 0f) continue
            if (first) {
                c.third.evaluate(params, normalizedTime, out)
                first = false
                acc = w[i]
            } else {
                c.third.evaluate(params, normalizedTime, tmp)
                acc += w[i]
                blendPoses(out, tmp, w[i] / acc, out)
            }
        }
    }

    private val motions = children.map { it.third }
    override val marks: List<ClipMark> = sharedMarks(motions)

    override val ikCurveChains: Set<String> by lazy { motions.flatMapTo(HashSet()) { it.ikCurveChains } }

    override fun ikWeight(chain: String, params: AnimParameters, normalizedTime: Float): Float? =
        blendIkWeights(chain, params, normalizedTime, motions, weights(params.getFloat(parameterX), params.getFloat(parameterY)))

    override fun mountPose(params: AnimParameters, normalizedTime: Float, out: MountPose): Boolean {
        val weights = weights(params.getFloat(parameterX), params.getFloat(parameterY))
        return blendMountPoses(params, normalizedTime, motions, weights, out)
    }

    override fun rootMotion(params: AnimParameters, from: Float, to: Float, loop: Boolean, root: RootBone, settings: RootMotionSettings, out: RootDelta): RootDelta =
        blendRootMotion(params, from, to, loop, root, settings, motions, weights(params.getFloat(parameterX), params.getFloat(parameterY)), out)
}

/**
 * A blend tree's second pose, kept between evaluations instead of allocated each frame. A tree never evaluates itself
 * (its children are other motions), so one pose per tree is enough.
 */
private class ScratchPose {
    private var pose: Pose? = null

    fun of(boneCount: Int): Pose = pose?.takeIf { it.boneCount == boneCount } ?: Pose(boneCount).also { pose = it }
}

/** A state without a clip plays the bind pose, so a new state runs before it has a clip. */
class RestMotion(private val rest: Pose? = null) : Motion {
    override fun duration(params: AnimParameters) = DURATION
    override fun evaluate(params: AnimParameters, normalizedTime: Float, out: Pose) {
        val r = rest
        if (r != null && r.boneCount == out.boneCount) { out.set(r); return }
        out.translations.fill(0f); out.scales.fill(1f)
        out.rotations.fill(0f); for (i in 0 until out.boneCount) out.rotations[i * 4 + 3] = 1f
    }

    companion object {
        const val DURATION = 1f

        fun of(skeleton: Skeleton): RestMotion {
            val pose = Pose(skeleton.boneCount)
            pose.setBones(skeleton, bind = true)
            return RestMotion(pose)
        }
    }
}
