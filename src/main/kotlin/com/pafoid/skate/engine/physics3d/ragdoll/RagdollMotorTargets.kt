package com.pafoid.skate.engine.physics3d.ragdoll

import org.joml.Matrix3f
import org.joml.Quaternionf

/**
 * Motor targets of a POWERED ragdoll (PHY-19b). A joint's target is the rotation of its child body's joint frame
 * relative to its parent body's, where the bodies would be if their bones stood in the animation pose:
 *
 * `frameA⁻¹ · offsetA⁻¹ · boneA⁻¹ · boneB · offsetB · frameB`
 *
 * with `bone` the bones' rotations in the animation pose (GameObject space), `offset` each body's rotation in its bone's
 * frame (`RagdollComponent.bodyOffsets`) and `frame` the joint frame in each body (`rotA` / `rotB`). The builder makes
 * the frames match at the bind pose, so the bind pose gives the identity target.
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
