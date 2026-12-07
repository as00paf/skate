package com.pafoid.skate.engine.physics3d.constraints

import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import org.joml.Matrix3f
import org.joml.Vector3f

/**
 * A cone-twist joint: twist about the frames' X axis (±[twistSpan]), swing about Z (±[swingSpan1]) and Y
 * (±[swingSpan2]). Frames are [rotA]/[rotB] at [pivotA]/[pivotB], in each body's local frame.
 */
class ConeTwistConstraint3D(
    val bodyA: IRigidBodyHandle,
    val bodyB: IRigidBodyHandle,
    val pivotA: Vector3f,
    val pivotB: Vector3f,
    val rotA: Matrix3f = Matrix3f(),
    val rotB: Matrix3f = Matrix3f(),
    val swingSpan1: Float = 1f,
    val swingSpan2: Float = 1f,
    val twistSpan: Float = 1f,
    /** Pose motor (PHY-19a); null: limp. Read when the joint is added to a world. */
    var motor: JointMotor? = null,
) : IPhysicsConstraint {
    override var rawJoint: Any? = null
}
