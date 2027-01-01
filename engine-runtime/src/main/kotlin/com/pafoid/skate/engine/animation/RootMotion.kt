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
 * Off by default: clips then play exactly as authored. When [enabled], the root's movement on the chosen axes leaves
 * the pose (pinned where the rest pose has it) and goes to gameplay through `Animator.consumeRootMotion()`.
 */
@Serializable
data class RootMotionSettings(
    val enabled: Boolean = false,
    /** Blank means the humanoid hips. */
    val rootBone: String = "",
    /** X and Z. */
    val horizontal: Boolean = true,
    /** Y: climbs. Off for locomotion, so the hips keep their bob. */
    val vertical: Boolean = false,
    val yaw: Boolean = true,
    /** For an object without a gameplay controller, such as a showcase character. */
    val applyToObject: Boolean = false,
)

/**
 * [translation] is in model units, in the character's frame at the start of the span, so gameplay applies it
 * relative to where the character faces; [yaw] is radians about +Y.
 */
class RootDelta {
    val translation = Vector3f()
    var yaw = 0f

    val isZero: Boolean get() = yaw == 0f && translation.lengthSquared() == 0f

    fun clear(): RootDelta { translation.zero(); yaw = 0f; return this }
    fun set(other: RootDelta): RootDelta { translation.set(other.translation); yaw = other.yaw; return this }

    /** For blending deltas that cover the same span. */
    fun addScaled(other: RootDelta, w: Float): RootDelta {
        translation.fma(w, other.translation)
        yaw += w * other.yaw
        return this
    }

    /** [next] starts where this span ends: its translation is turned by this span's yaw. */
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

/**
 * The root movement the body makes itself while a clip plays, in the character's frame: the pose leaves it out.
 * [off] is how far from the body the pose stands, in world space, for a clip that goes closer past an obstacle than the
 * body may; null: on the body. [lean] turns the pose about the side axis through the feet, radians, + tips it forward:
 * the body itself stays upright.
 */
data class RootAxes(
    val side: Boolean = false,
    val up: Boolean = false,
    val forward: Boolean = false,
    val off: Vector3f? = null,
    val lean: Float = 0f,
) {
    /** Up and forward off the body, in model units; see [drawnAt]. */
    var lift = 0f
        private set
    var ahead = 0f
        private set

    val any: Boolean get() = side || up || forward || lift != 0f || ahead != 0f

    /** With [off] seen from the character's [world] matrix of this frame. */
    fun drawnAt(world: Matrix4f): RootAxes {
        val away = off ?: return this
        val local = Matrix4f(world).invert().transformDirection(Vector3f(away))
        return copy(off = null).offBy(local.y, local.z)
    }

    private fun offBy(up: Float, forward: Float) = also {
        it.lift = up
        it.ahead = forward
    }

    companion object {
        val NONE = RootAxes()
    }
}

class RootBone(val index: Int, val name: String, bindLocal: Matrix4f, parentModel: Matrix4f) {
    val bindLocal = Matrix4f(bindLocal)
    val parentModel = Matrix4f(parentModel)
    internal val parentInverse = Matrix4f(parentModel).invert()
    internal val restModel = Matrix4f(parentModel).mul(bindLocal)
    internal val restRotation: Quaternionf = restModel.getNormalizedRotation(Quaternionf())

    /** Goes before a local transform of this bone to turn it by [yaw] radians about the character's +Y. */
    internal fun turnedBy(yaw: Float): Matrix4f = Matrix4f(parentInverse).rotateY(yaw).mul(parentModel)

    companion object {
        /** [name] exact, then ignoring case; blank: the first bone that maps to the humanoid hips. */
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
 * Built like `Animation.update` builds the local matrix; a missing channel means no change. [offsets] (the authored
 * movement of a clip loaded in place) moves the bone in model space, metres. They hold the whole movement, so the
 * translation channel (the height the pose keeps) is left out with them: the climb is not counted twice.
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

    /** [time] is clamped to the clip. */
    fun local(root: RootBone, time: Float, out: Matrix4f): Matrix4f {
        val t = time.coerceIn(0f, duration.coerceAtLeast(0f))
        pos.zero(); rot.identity(); scl.set(1f)
        if (offsets == null) translation?.sampleVector3f(t, pos)
        rotation?.sampleQuaternionf(t, rot)
        scale?.sampleVector3f(t, scl)
        anim.translationRotateScale(pos, rot.normalize(), scl)
        out.set(root.bindLocal).mul(anim)
        val o = offsets ?: return out
        o.sampleVector3f(t, offset)
        return out.set(Matrix4f(root.parentModel).mul(out).translateLocal(offset).let { root.parentInverse.mul(it, it) })
    }

    companion object {
        fun of(clip: Animation, boneName: String): RootTrack? {
            val channels = clip.channels.filter { it.targetNodeName == boneName }
            val offsets = clip.rootOffsets?.takeIf { clip.rootOffsetsBone == boneName }
            if (channels.isEmpty() && offsets == null) return null
            fun path(p: AnimationPath) = channels.firstOrNull { it.path == p }?.sampler
            return RootTrack(path(AnimationPath.TRANSLATION), path(AnimationPath.ROTATION), path(AnimationPath.SCALE), clip.duration, offsets)
        }
    }
}

object RootMotion {
    private val tmpLocal = ThreadLocal.withInitial { Matrix4f() }
    private val tmpModel = ThreadLocal.withInitial { Matrix4f() }
    private val tmpRot = ThreadLocal.withInitial { Quaternionf() }
    private val tmpVec = ThreadLocal.withInitial { Vector3f() }

    /** Heading is radians about +Y relative to the rest pose's forward axis, projected on the ground. */
    fun heading(root: RootBone, local: Matrix4f, outPos: Vector3f): Float {
        val model = tmpModel.get().set(root.parentModel).mul(local)
        model.getTranslation(outPos)
        val turn = model.getNormalizedRotation(tmpRot.get()).mul(Quaternionf(root.restRotation).conjugate())
        val forward = turn.transform(tmpVec.get().set(0f, 0f, 1f))
        return if (forward.x * forward.x + forward.z * forward.z < 1e-12f) 0f else atan2(forward.x, forward.z)
    }

    /**
     * With [loop], times are unrolled and each cycle's movement adds up, so a walk keeps going forward across the loop
     * instead of jumping back. Without it both times are clamped to the clip.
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
            val c = cos(ya)
            val s = sin(ya)
            d.set(d.x * c - d.z * s, d.y, d.x * s + d.z * c)
        }
        out.translation.set(if (settings.horizontal) d.x else 0f, if (settings.vertical) d.y else 0f, if (settings.horizontal) d.z else 0f)
        out.yaw = if (settings.yaw) wrap(yb - ya) else 0f
        return out
    }

    /** Position and (when yaw is extracted) heading go back to the rest pose's; pitch and roll (a vault's lean) stay. */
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

    /** Puts the root back at its rest place on [axes]; the other axes and, without a lean, its rotation stay. */
    fun pin(local: Matrix4f, root: RootBone, axes: RootAxes): Matrix4f {
        if (!axes.any) return local
        val model = tmpModel.get().set(root.parentModel).mul(local)
        val rest = root.restModel
        model.setTranslation(
            if (axes.side) rest.m30() else model.m30(),
            if (axes.up) rest.m31() else model.m31(),
            if (axes.forward) rest.m32() else model.m32(),
        )
        if (axes.lean != 0f) model.rotateLocalX(axes.lean)
        model.translateLocal(0f, axes.lift, axes.ahead)
        return local.set(root.parentInverse).mul(model)
    }

    fun pin(pose: Pose, root: RootBone, axes: RootAxes) {
        if (!axes.any || root.index !in 0 until pose.boneCount) return
        pose.setBone(root.index, pin(pose.toMatrix(root.index, Matrix4f()), root, axes))
    }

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
