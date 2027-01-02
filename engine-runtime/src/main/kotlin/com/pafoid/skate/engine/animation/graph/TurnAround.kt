package com.pafoid.skate.engine.animation.graph

import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.edit.ClipRig
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import kotlinx.serialization.Serializable
import org.joml.Matrix4f
import org.joml.Quaternionf
import kotlin.math.PI

/**
 * For a character that also goes backwards without turning round, like a skater who rides fakie: [parameter] is a
 * float, 0 while it goes the way its clips face, 1 while it goes the other way.
 */
@Serializable
data class TurnAroundDef(
    val parameter: String,
    /** Or any name of the same humanoid bone: this one and all above it look where the character goes. */
    val bone: String = "Spine",
    /**
     * States that turn the whole body when they start with the parameter at 0.5 or more: left and right swapped and
     * half a turn, so a push rolls the other way. When the body itself turns half round meanwhile, as to step off and
     * walk on, the clip stops turning.
     */
    val turning: List<String> = emptyList(),
    /** States that keep the feet as the state before them had them, and only turn [bone]. */
    val keeping: List<String> = emptyList(),
    /** As [keeping], but [bone] stays as the clip has it: a hand holds on to what the feet stand on. */
    val holding: List<String> = emptyList(),
) {
    internal fun turns(state: String, before: Boolean, parameters: AnimParameters): Boolean = when (state) {
        in turning -> parameters.getFloat(parameter) >= HALF
        in keeping, in holding -> before
        else -> false
    }

    /** How far [bone] turns from where a state has it that has the body [turned]. */
    internal fun look(state: String, turned: Boolean, parameters: AnimParameters): Float {
        if (state !in turning && state !in keeping) return 0f
        val backward = parameters.getFloat(parameter).coerceIn(0f, 1f)
        return if (turned) 1f - backward else backward
    }

    private companion object {
        const val HALF = 0.5f
    }
}

/** Turns poses of one skeleton the other way; [bone] as in [TurnAroundDef]. */
class PoseTurn(skeleton: Skeleton, bone: String) {
    private val rig = ClipRig(skeleton)
    private val mirror = PoseMirror(skeleton)
    private val spine = BoneTilts.resolve(skeleton, bone)?.index ?: -1
    private val hips = if (spine < 0) -1 else rig.parents[spine]
    private val root = if (hips < 0) null else RootBone.resolve(skeleton, rig.names[hips])
    private val above = (0 until rig.boneCount).filter { bone ->
        bone != spine && generateSequence(bone) { rig.parents[it] }.takeWhile { it >= 0 }.any { it == spine }
    }
    private val locals = Array(rig.boneCount) { Matrix4f() }
    private val other = Pose(rig.boneCount)
    private val target = Matrix4f()
    private val from = Quaternionf()
    private val to = Quaternionf()

    /** By [yaw] radians about the model's up axis, the hips and all they carry. */
    fun turn(pose: Pose, yaw: Float) {
        val root = root ?: return
        pose.setBone(hips, pose.toMatrix(hips, target).mulLocal(root.turnedBy(yaw)))
    }

    /** The upper body of [pose] goes [share] of the way to where it has to be to look the other way. */
    fun look(pose: Pose, share: Float) {
        if (hips < 0 || share < LEAST) return
        other.set(pose)
        mirror.apply(other)
        turn(other, PI.toFloat())
        val looking = Matrix4f(global(other, spine))
        global(pose, hips).invert().mul(looking, target)
        target.getUnnormalizedRotation(to).normalize()
        turn(pose, spine, share)
        for (bone in above) {
            val at = bone * QUAT
            to.set(other.rotations[at], other.rotations[at + 1], other.rotations[at + 2], other.rotations[at + 3])
            turn(pose, bone, share)
        }
    }

    private fun turn(pose: Pose, bone: Int, share: Float) {
        val at = bone * QUAT
        from.set(pose.rotations[at], pose.rotations[at + 1], pose.rotations[at + 2], pose.rotations[at + 3])
        from.slerp(to, share)
        pose.rotations[at] = from.x
        pose.rotations[at + 1] = from.y
        pose.rotations[at + 2] = from.z
        pose.rotations[at + 3] = from.w
    }

    private fun global(pose: Pose, bone: Int): Matrix4f {
        for (i in locals.indices) pose.toMatrix(i, locals[i])
        return IkSolvers.globalOf(rig.parents, locals, bone)
    }

    private companion object {
        const val QUAT = 4
        const val LEAST = 1e-3f
    }
}
