package com.pafoid.skate.engine.animation.hold

import com.pafoid.skate.engine.animation.ik.IkRig
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix4f

/** Closes the fingers of the hands that IK has just put on something. */
object HandGrips {
    /** Every arm of [ik] with a hand shape, as much as its IK applies. */
    fun apply(ik: IkRig, skeleton: Skeleton, locals: Array<Matrix4f>) {
        val holding = ik.twoBone.filter { it.handShape != null && it.weight > 0f }
        val rig = (if (holding.isEmpty()) null else ArmsRig.of(skeleton)) ?: return
        val posing = ArmPosing(rig, locals)
        for (arm in holding) {
            val shape = arm.handShape
            val bone = skeleton.getBoneByName(arm.endBone)?.index
            val hand = listOf(rig.left, rig.right).firstOrNull { it.hand == bone }
            if (shape != null && hand != null) {
                posing.rollForearm(hand, arm.weight)
                hand.fingers.forEach { posing.curl(it, shape, arm.weight) }
            }
        }
    }
}
