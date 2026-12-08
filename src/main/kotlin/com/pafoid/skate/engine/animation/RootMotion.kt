package com.pafoid.skate.engine.animation

import com.pafoid.skate.engine.animation.graph.Pose
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.data.models.animations.AnimationSampler
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import kotlinx.serialization.Serializable
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Runtime root motion (ANI-45, ANI-33 §4.1). Off by default: clips then play exactly as authored. When [enabled], the
 * root bone's movement on the chosen axes leaves the pose (the pose plays in place, the root pinned where the rest
 * pose has it) and goes to gameplay through `Animator.consumeRootMotion()`.
 */
@Serializable
data class RootMotionSettings(
    val enabled: Boolean = false,
    /** The bone whose movement is extracted; blank means the humanoid hips. */
    val rootBone: String = "",
    /** Movement along the ground (X and Z). */
    val horizontal: Boolean = true,
    /** Movement up and down (Y): climbs. Off for locomotion, so the hips keep their bob. */
    val vertical: Boolean = false,
    /** Turning about the up axis. */
    val yaw: Boolean = true,
    /**
     * The animation system moves the object's Transform itself (for an object without a gameplay controller, such as
     * a showcase character). Off: the movement waits in `Animator.consumeRootMotion()` for gameplay.
     */
    val applyToObject: Boolean = false,
)

/**
 * The root's movement over a span of time. [translation] is in model units, in the character's frame at the start of
 * the span (so gameplay applies it relative to where the character faces); [yaw] is in radians about +Y.
 */
class RootDelta {
    val translation = Vector3f()
    var yaw = 0f

    val isZero: Boolean get() = yaw == 0f && translation.lengthSquared() == 0f

    fun clear(): RootDelta { translation.zero(); yaw = 0f; return this }
    fun set(other: RootDelta): RootDelta { translation.set(other.translation); yaw = other.yaw; return this }

    /** Adds [w] × [other] (blending deltas that cover the same span). */
    fun addScaled(other: RootDelta, w: Float): RootDelta {
        translation.fma(w, other.translation)
        yaw += w * other.yaw
        return this
    }

    /** Appends [next], a span that starts where this one ends: its translation is turned by this span's yaw. */
    fun append(next: RootDelta): RootDelta {
        val c = cos(yaw)
        val s = sin(yaw)
        val x = next.translation.x
        val z = next.translation.z
        translation.add(x * c + z * s, next.translation.y, -x * s + z * c)
        yaw += next.yaw
        return this
    }

    override fun toString() = "RootDelta(translation=$translation, yaw=$yaw)"
}

/** The resolved root bone: its index, bind local matrix and its parent's bind matrix in model space. */
class RootBone(val index: Int, val name: String, bindLocal: Matrix4f, parentModel: Matrix4f) {
    val bindLocal = Matrix4f(bindLocal)
    val parentModel = Matrix4f(parentModel)
    internal val parentInverse = Matrix4f(parentModel).invert()
    internal val restModel = Matrix4f(parentModel).mul(bindLocal)
    internal val restRotation: Quaternionf = restModel.getNormalizedRotation(Quaternionf())

    companion object {
        /**
         * [name] when given (exact, then ignoring case), else the first bone that maps to the humanoid hips. Null when
         * nothing matches.
         */
        fun resolve(skeleton: Skeleton, name: String = ""): RootBone? {
            var found: RootBone? = null
            fun matches(bone: Bone, exact: Boolean) = when {
                name.isBlank() -> HumanoidBone.fromName(bone.name) == HumanoidBone.HIPS
                exact -> bone.name == name.trim()
                else -> bone.name.equals(name.trim(), ignoreCase = true)
            }
            fun walk(bone: Bone, parentModel: Matrix4f, exact: Boolean) {
                if (found != null) return
                if (bone.index in 0 until skeleton.boneCount && matches(bone, exact)) {
                    found = RootBone(bone.index, bone.name, bone.bindLocalTransform, parentModel)
                    return
                }
                val model = Matrix4f(parentModel).mul(bone.bindLocalTransform)
                bone.children.forEach { walk(it, model, exact) }
            }
            walk(skeleton.rootBone, Matrix4f(), exact = true)
            if (found == null && name.isNotBlank()) walk(skeleton.rootBone, Matrix4f(), exact = false)
            return found
        }
    }
}

/**
 * One clip's channels for the root bone, sampled without a skeleton. The local matrix is built like
 * `Animation.update` builds it (the bind local times the sampled TRS); a missing channel means no change. [offsets]
 * (`Animation.rootOffsets`, the authored movement of a clip loaded in place) moves the bone in model space, metres.
 */
class RootTrack(
    private val translation: AnimationSampler?,
    private val rotation: AnimationSampler?,
    private val scale: AnimationSampler?,
    val duration: Float,
    private val offsets: AnimationSampler? = null,
) {
    private val offset = Vector3f()

    private val pos = Vector3f()
    private val rot = Quaternionf()
    private val scl = Vector3f()
    private val anim = Matrix4f()

    /** The root's local matrix at [time] seconds, clamped to the clip. */
    fun local(root: RootBone, time: Float, out: Matrix4f): Matrix4f {
        val t = time.coerceIn(0f, duration.coerceAtLeast(0f))
        pos.zero(); rot.identity(); scl.set(1f)
        translation?.sampleVector3f(t, pos)
        rotation?.sampleQuaternionf(t, rot)
        scale?.sampleVector3f(t, scl)
        anim.translationRotateScale(pos, rot.normalize(), scl)
        out.set(root.bindLocal).mul(anim)
        val o = offsets ?: return out
        // Model space: parent⁻¹ · T(offset) · parent · local, so a scaled parent does not scale the metres.
        o.sampleVector3f(t, offset)
        return out.set(Matrix4f(root.parentModel).mul(out).translateLocal(offset).let { root.parentInverse.mul(it, it) })
    }

    companion object {
        /** [clip]'s track for the bone [boneName], or null when the clip does not animate it. */
        fun of(clip: Animation, boneName: String): RootTrack? {
            val channels = clip.channels.filter { it.targetNodeName == boneName }
            val offsets = clip.rootOffsets?.takeIf { clip.rootOffsetsBone == boneName }
            if (channels.isEmpty() && offsets == null) return null
            fun path(p: AnimationPath) = channels.firstOrNull { it.path == p }?.sampler
            return RootTrack(path(AnimationPath.TRANSLATION), path(AnimationPath.ROTATION), path(AnimationPath.SCALE), clip.duration, offsets)
        }
    }
}

/** Pure root-motion maths: extraction over a time span, and pinning the root in place. */
object RootMotion {
    private val tmpLocal = ThreadLocal.withInitial { Matrix4f() }
    private val tmpModel = ThreadLocal.withInitial { Matrix4f() }
    private val tmpRot = ThreadLocal.withInitial { Quaternionf() }
    private val tmpVec = ThreadLocal.withInitial { Vector3f() }

    /**
     * The root's model-space position for the [local] matrix in [outPos], and its heading: radians about +Y, relative
     * to the rest pose's heading (the turn of the rest forward axis, projected on the ground).
     */
    fun heading(root: RootBone, local: Matrix4f, outPos: Vector3f): Float {
        val model = tmpModel.get().set(root.parentModel).mul(local)
        model.getTranslation(outPos)
        val turn = model.getNormalizedRotation(tmpRot.get()).mul(Quaternionf(root.restRotation).conjugate())
        val forward = turn.transform(tmpVec.get().set(0f, 0f, 1f))
        return if (forward.x * forward.x + forward.z * forward.z < 1e-12f) 0f else atan2(forward.x, forward.z)
    }

    /**
     * The movement of [track]'s root from [from] to [to] seconds into [out]. With [loop], times are unrolled (1.5 s in a
     * 1 s clip is half way through the second cycle) and each cycle's movement adds up, so a walk keeps going forward
     * across the loop instead of jumping back. Without it both times are clamped to the clip. Zero when [to] ≤ [from].
     */
    fun extract(track: RootTrack, root: RootBone, settings: RootMotionSettings, from: Float, to: Float, loop: Boolean, out: RootDelta): RootDelta {
        out.clear()
        val duration = track.duration
        if (to <= from || duration <= 0f) return out
        if (!loop) return segment(track, root, settings, from.coerceIn(0f, duration), to.coerceIn(0f, duration), out)
        val part = RootDelta()
        var cycle = floor(from / duration)
        while (cycle * duration < to) {
            val start = maxOf(from, cycle * duration) - cycle * duration
            val end = minOf(to, (cycle + 1f) * duration) - cycle * duration
            if (end > start) out.append(segment(track, root, settings, start, end, part))
            cycle += 1f
        }
        return out
    }

    private fun segment(track: RootTrack, root: RootBone, settings: RootMotionSettings, a: Float, b: Float, out: RootDelta): RootDelta {
        val local = tmpLocal.get()
        val pa = Vector3f()
        val pb = Vector3f()
        val ya = heading(root, track.local(root, a, local), pa)
        val yb = heading(root, track.local(root, b, local), pb)
        val d = pb.sub(pa)
        if (settings.yaw) {
            // Into the frame the character faces at the span's start (the pose's own turn is pinned out).
            val c = cos(ya)
            val s = sin(ya)
            d.set(d.x * c - d.z * s, d.y, d.x * s + d.z * c)
        }
        out.translation.set(if (settings.horizontal) d.x else 0f, if (settings.vertical) d.y else 0f, if (settings.horizontal) d.z else 0f)
        out.yaw = if (settings.yaw) wrap(yb - ya) else 0f
        return out
    }

    /**
     * Pins the root's [local] matrix in place on [settings]' axes: its model-space position goes back to the rest
     * pose's on those axes, and its heading is turned back to the rest heading when yaw is extracted. Pitch and roll
     * (a vault's lean) stay.
     */
    fun pin(local: Matrix4f, root: RootBone, settings: RootMotionSettings): Matrix4f {
        val pos = Vector3f()
        val h = if (settings.yaw) heading(root, local, pos) else 0f
        val model = tmpModel.get().set(root.parentModel).mul(local)
        model.getTranslation(pos)
        val rest = root.restModel.getTranslation(tmpVec.get())
        if (settings.horizontal) { pos.x = rest.x; pos.z = rest.z }
        if (settings.vertical) pos.y = rest.y
        model.setTranslation(0f, 0f, 0f)
        val pinned = Matrix4f().translation(pos).rotateY(-h).mul(model)
        return local.set(root.parentInverse).mul(pinned)
    }

    /** [pin] on bone [RootBone.index] of [pose]. */
    fun pin(pose: Pose, root: RootBone, settings: RootMotionSettings) {
        if (root.index !in 0 until pose.boneCount) return
        val m = pose.toMatrix(root.index, Matrix4f())
        pose.setBone(root.index, pin(m, root, settings))
    }

    private fun wrap(a: Float): Float {
        var r = a
        val twoPi = (2.0 * PI).toFloat()
        while (r > PI) r -= twoPi
        while (r < -PI) r += twoPi
        return r
    }
}
