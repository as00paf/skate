package com.pafoid.skate.engine.animation.ik

import com.pafoid.skate.engine.animation.hold.ArmPosing
import com.pafoid.skate.engine.animation.hold.ArmsRig
import com.pafoid.skate.engine.animation.hold.HandShape
import com.pafoid.skate.engine.animation.hold.PalmGrip
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.WeakHashMap
import kotlin.math.PI

enum class CarrySide { LEFT, RIGHT;
    companion object {
        /** Null for any socket that is not a hand. */
        fun ofSocket(socket: String): CarrySide? = when {
            socket.equals("rightHand", ignoreCase = true) -> RIGHT
            socket.equals("leftHand", ignoreCase = true) -> LEFT
            else -> null
        }
    }
}

/**
 * The arm hangs beside the hip with the palm to the body and the fingers hooked under what it carries. It moves with
 * the hips, so it also lies along the body while the character swims pitched, and swings with a part of the clip's own
 * swing. Only that arm changes.
 */
object CarryArm {
    /** The right palm from the hips (+Z forward, +Y up, right at -X), metres on the default character. */
    private val GRIP = Vector3f(-0.28f, -0.03f, 0.02f)

    /** From the shoulder, metres: back and a little out. */
    private val POLE = Vector3f(-0.12f, -0.25f, -0.4f)

    /** Metres the palm moves and radians it turns for an upper arm level ahead. */
    private const val SWING = 0.2f
    private const val SWING_TURN = 0.35f

    /** The share of the hips' turn it follows, up to [UPRIGHT] radians; all of it from [LYING] on. */
    private const val HIP_SWING = 0.3f
    private const val UPRIGHT = 0.5f
    private const val LYING = 0.8f

    /** Fingers down, thumb ahead: each palm faces the body. */
    val HANGING: Quaternionf get() = Quaternionf().rotationX(PI.toFloat() / 2f)

    private class Hips(val bone: Int, val restInverse: Quaternionf)

    private val hips = WeakHashMap<Skeleton, Hips?>()

    /** Returns false when nothing changed (no weight, or a skeleton without humanoid arms). */
    fun apply(skeleton: Skeleton, locals: Array<Matrix4f>, side: CarrySide, weight: Float): Boolean {
        val w = weight.coerceIn(0f, 1f)
        val rig = ArmsRig.of(skeleton)?.takeIf { w > 0f && it.bind.size <= locals.size } ?: return false
        val hips = hipsOf(skeleton) ?: return false
        val palm = target(rig, hips, locals, side)
        val hand = rig.hand(side)
        val wrist = Vector3f()
        val turn = Quaternionf()
        hand.wristFor(palm, wrist, turn)
        val pole = frame(rig, hips, locals).transform(Vector3f(POLE).mul(mirror(side), 1f, 1f).mul(rig.scale))
            .add(rig.positionOf(locals, hand.upper))
        IkSolvers.solveTwoBone(rig.parents, locals, hand.upper, hand.lower, hand.hand, wrist, pole, w, turn)
        val posing = ArmPosing(rig, locals)
        posing.rollForearm(hand, w)
        hand.fingers.forEach { posing.curl(it, HandShape.HOOK, w) }
        return true
    }

    /** Where the clip in [locals] wants the palm; null without the bones. */
    fun target(skeleton: Skeleton, locals: Array<Matrix4f>, side: CarrySide): PalmGrip? =
        ArmsRig.of(skeleton)?.let { rig -> hipsOf(skeleton)?.let { target(rig, it, locals, side) } }

    /** Where the palm is in a finished pose, given its bones in model space. */
    fun palm(skeleton: Skeleton, globals: Array<Matrix4f>, side: CarrySide): PalmGrip? =
        ArmsRig.of(skeleton)?.hand(side)?.let { hand -> globals.getOrNull(hand.hand)?.let(hand::palmOf) }

    private fun target(rig: ArmsRig, hips: Hips, locals: Array<Matrix4f>, side: CarrySide): PalmGrip {
        val frame = frame(rig, hips, locals)
        val hand = rig.hand(side)
        val upper = rig.positionOf(locals, hand.lower).sub(rig.positionOf(locals, hand.upper)).normalize()
        val swing = frame.transformInverse(upper).z
        val at = Vector3f(GRIP).mul(mirror(side), 1f, 1f).add(0f, 0f, swing * SWING).mul(rig.scale)
        val origin = rig.positionOf(locals, hips.bone)
        val turn = Quaternionf(frame).rotateX(-swing * SWING_TURN).mul(HANGING)
        return PalmGrip(frame.transform(at).add(origin), turn)
    }

    private fun mirror(side: CarrySide) = if (side == CarrySide.RIGHT) 1f else -1f

    /**
     * How the hips turned from the bind pose. A runner's hips swing: what hangs from the hand takes only [HIP_SWING]
     * of it, but all of a body that lies down to swim.
     */
    private fun frame(rig: ArmsRig, hips: Hips, locals: Array<Matrix4f>): Quaternionf {
        val now = IkSolvers.globalOf(rig.parents, locals, hips.bone).getUnnormalizedRotation(Quaternionf()).normalize()
        now.mul(hips.restInverse)
        val lying = ((now.angle() - UPRIGHT) / (LYING - UPRIGHT)).coerceIn(0f, 1f)
        return Quaternionf().slerp(now, HIP_SWING + (1f - HIP_SWING) * lying)
    }

    private fun hipsOf(skeleton: Skeleton): Hips? = synchronized(hips) {
        if (skeleton !in hips) hips[skeleton] = measureHips(skeleton)
        hips[skeleton]
    }

    private fun measureHips(skeleton: Skeleton): Hips? = ArmsRig.of(skeleton)?.let { rig ->
        skeleton.getAllBones().firstOrNull { HumanoidBone.fromName(it.name) == HumanoidBone.HIPS }?.index?.let { bone ->
            val rest = IkSolvers.globalOf(rig.parents, rig.bind, bone).getUnnormalizedRotation(Quaternionf())
            Hips(bone, rest.normalize().invert())
        }
    }
}
