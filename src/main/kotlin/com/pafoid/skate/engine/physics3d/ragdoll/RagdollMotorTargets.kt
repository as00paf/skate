package com.pafoid.skate.engine.physics3d.ragdoll

import org.joml.Matrix3f
import org.joml.Quaternionf

/**
 * A joint's target is its child joint frame relative to its parent's with the bones in the animation pose: `frameA⁻¹ ·
 * offsetA⁻¹ · boneA⁻¹ · boneB · offsetB · frameB`. The frames match at the bind pose, so it gives the identity target.
 */
object RagdollMotorTargets {
    fun target(
        boneA: Quaternionf, boneB: Quaternionf, offsetA: Quaternionf, offsetB: Quaternionf,
        frameA: Matrix3f, frameB: Matrix3f, out: Quaternionf = Quaternionf(),
    ): Quaternionf {
        val a = Quaternionf(boneA).mul(offsetA).mul(Quaternionf().setFromNormalized(frameA))
        val b = Quaternionf(boneB).mul(offsetB).mul(Quaternionf().setFromNormalized(frameB))
        return out.set(a).conjugate().mul(b).normalize()
    }
}
