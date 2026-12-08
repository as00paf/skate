package com.pafoid.skate.engine.animation.graph

import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.RootDelta
import com.pafoid.skate.engine.animation.RootMotion
import com.pafoid.skate.engine.animation.RootMotionSettings
import com.pafoid.skate.engine.animation.RootTrack
import com.pafoid.skate.engine.animation.WarpWindow
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationSampler
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton

/** Produces a pose for a normalized time in [0,1]. Implementations must not touch GL. */
interface Motion {
    /** Duration in seconds at speed 1 (blend trees blend their children's durations). */
    fun duration(params: AnimParameters): Float
    fun evaluate(params: AnimParameters, normalizedTime: Float, out: Pose)

    /**
     * The clip's IK weight curve for [chain] at [normalizedTime] (ANI-32), in [0, 1]; null when this motion has no
     * curve for it (the chain's weight is then unchanged).
     */
    fun ikWeight(chain: String, params: AnimParameters, normalizedTime: Float): Float? = null

    /** Chains this motion has IK weight curves for. */
    val ikCurveChains: Set<String> get() = emptySet()

    /**
     * The [root]'s movement from [from] to [to] (normalized times, unrolled when [loop]: 1.5 is half way through the
     * second cycle) into [out] (ANI-45). Zero for motions without clips.
     */
    fun rootMotion(params: AnimParameters, from: Float, to: Float, loop: Boolean, root: RootBone, settings: RootMotionSettings, out: RootDelta): RootDelta =
        out.clear()

    /** The clip's warp windows (ANI-47), in clip seconds; blend trees have none. */
    val warpWindows: List<WarpWindow> get() = emptyList()
}

/** Blends children's root movement over the same span by [weights] (normalized by their sum). */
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

/** Blends children's IK curve weights by [weights]; a child without a curve counts as 1. Null when no child has one. */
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

/** Source of raw clip samples at an absolute time in seconds. */
fun interface ClipSource {
    fun sample(time: Float, out: Pose)
}

class ClipMotion(
    val name: String,
    private val clipDuration: Float,
    /** IK weight curves by chain name, sampled at clip time in seconds (one value per key). */
    private val ikWeights: Map<String, AnimationSampler> = emptyMap(),
    /** The clip's channels for a root bone by name, for root motion; null when the clip has none. */
    private val rootTracks: ((String) -> RootTrack?)? = null,
    /** Warp windows in clip seconds (ANI-47). */
    override val warpWindows: List<WarpWindow> = emptyList(),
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

    override val ikCurveChains: Set<String> get() = ikWeights.keys

    override fun ikWeight(chain: String, params: AnimParameters, normalizedTime: Float): Float? {
        val sampler = ikWeights[chain] ?: return null
        val out = FloatArray(1)
        sampler.sample(normalizedTime.coerceIn(0f, 1f) * clipDuration, out)
        return out[0].coerceIn(0f, 1f)
    }

    companion object {
        /** Adapts an [Animation] by evaluating it on [skeleton] and snapshotting the local transforms. */
        fun of(animation: Animation, skeleton: Skeleton) = ClipMotion(animation.name, animation.duration, animation.ikWeights, { RootTrack.of(animation, it) }, animation.warpWindows) { time, out ->
            animation.update(time, skeleton)
            for (bone in skeleton.getAllBones()) if (bone.index < out.boneCount) out.setBone(bone.index, bone.localTransform)
        }
    }
}

/** 1D blend tree: children sorted by threshold, the adjacent pair around [parameter] is blended. */
class BlendTree1D(
    val parameter: String,
    children: List<Pair<Float, Motion>>,
) : Motion {
    private val children = children.sortedBy { it.first }

    init { require(children.isNotEmpty()) { "BlendTree1D needs at least one child" } }

    /** Returns (lowerIndex, upperIndex, weightOfUpper). */
    internal fun select(value: Float): Triple<Int, Int, Float> = BlendWeights.select1D(thresholds, value)

    private val thresholds = this.children.map { it.first }

    override fun duration(params: AnimParameters): Float {
        val (lo, hi, w) = select(params.getFloat(parameter))
        val a = children[lo].second.duration(params)
        return a + (children[hi].second.duration(params) - a) * w
    }

    override fun evaluate(params: AnimParameters, normalizedTime: Float, out: Pose) {
        val (lo, hi, w) = select(params.getFloat(parameter))
        children[lo].second.evaluate(params, normalizedTime, out)
        if (lo == hi || w <= 0f) return
        val tmp = Pose(out.boneCount)
        children[hi].second.evaluate(params, normalizedTime, tmp)
        blendPoses(out, tmp, w, out)
    }

    override val ikCurveChains: Set<String> by lazy { this.children.flatMapTo(HashSet()) { it.second.ikCurveChains } }

    override fun ikWeight(chain: String, params: AnimParameters, normalizedTime: Float): Float? {
        val (lo, hi, w) = select(params.getFloat(parameter))
        if (lo == hi || w <= 0f) return children[lo].second.ikWeight(chain, params, normalizedTime)
        return blendIkWeights(chain, params, normalizedTime, listOf(children[lo].second, children[hi].second), floatArrayOf(1f - w, w))
    }

    override fun rootMotion(params: AnimParameters, from: Float, to: Float, loop: Boolean, root: RootBone, settings: RootMotionSettings, out: RootDelta): RootDelta {
        val (lo, hi, w) = select(params.getFloat(parameter))
        if (lo == hi || w <= 0f) return children[lo].second.rootMotion(params, from, to, loop, root, settings, out)
        return blendRootMotion(params, from, to, loop, root, settings, listOf(children[lo].second, children[hi].second), floatArrayOf(1f - w, w), out)
    }
}

/** 2D blend tree using normalized inverse-distance weights over children positioned in (x, y) parameter space. */
class BlendTree2D(
    val parameterX: String,
    val parameterY: String,
    private val children: List<Triple<Float, Float, Motion>>,
) : Motion {
    init { require(children.isNotEmpty()) { "BlendTree2D needs at least one child" } }

    private val xs = FloatArray(children.size) { children[it].first }
    private val ys = FloatArray(children.size) { children[it].second }

    internal fun weights(x: Float, y: Float): FloatArray = BlendWeights.blend2D(xs, ys, x, y)

    override fun duration(params: AnimParameters): Float {
        val w = weights(params.getFloat(parameterX), params.getFloat(parameterY))
        return children.indices.sumOf { (w[it] * children[it].third.duration(params)).toDouble() }.toFloat()
    }

    override fun evaluate(params: AnimParameters, normalizedTime: Float, out: Pose) {
        val w = weights(params.getFloat(parameterX), params.getFloat(parameterY))
        var acc = 0f
        var first = true
        val tmp = Pose(out.boneCount)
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

    override val ikCurveChains: Set<String> by lazy { motions.flatMapTo(HashSet()) { it.ikCurveChains } }

    override fun ikWeight(chain: String, params: AnimParameters, normalizedTime: Float): Float? =
        blendIkWeights(chain, params, normalizedTime, motions, weights(params.getFloat(parameterX), params.getFloat(parameterY)))

    override fun rootMotion(params: AnimParameters, from: Float, to: Float, loop: Boolean, root: RootBone, settings: RootMotionSettings, out: RootDelta): RootDelta =
        blendRootMotion(params, from, to, loop, root, settings, motions, weights(params.getFloat(parameterX), params.getFloat(parameterY)), out)
}

/**
 * What a state without a clip plays: the [rest] pose (the skeleton's bind pose), or the identity pose
 * without one, for [DURATION] seconds. A new state therefore runs before it has a clip.
 */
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

        /** The bind pose of [skeleton]. */
        fun of(skeleton: Skeleton): RestMotion {
            val pose = Pose(skeleton.boneCount)
            for (bone in skeleton.getAllBones()) if (bone.index < pose.boneCount) pose.setBone(bone.index, bone.bindLocalTransform)
            return RestMotion(pose)
        }
    }
}
