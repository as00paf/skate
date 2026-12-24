package com.pafoid.skate.engine.animation.hold

import com.pafoid.skate.engine.animation.ik.IkSolvers
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.atan2

private const val FOREARM_TWIST = 0.6f

/** Turns single bones of one pose, given by its local matrices. */
internal class ArmPosing(private val rig: ArmsRig, private val locals: Array<Matrix4f>) {
    /** Shares the wrist's roll with the forearm, as a real one does, so the skin at the wrist does not wring. */
    fun rollForearm(hand: HandRig, weight: Float) {
        val local = locals[hand.hand]
        val bone = local.getTranslation(Vector3f()).normalize()
        val turned = local.getUnnormalizedRotation(Quaternionf()).normalize()
        val away = Quaternionf(turned).mul(Quaternionf(hand.restHand).conjugate())
        val roll = 2f * atan2(Vector3f(away.x, away.y, away.z).dot(bone), away.w)
        val share = Quaternionf().rotationAxis(wrapped(roll) * FOREARM_TWIST * weight, bone)
        val global = rotationOf(hand.hand)
        locals[hand.lower].rotate(share)
        val now = rotationOf(hand.hand)
        turnGlobal(hand.hand, global.mul(now.conjugate()))
    }

    fun curl(chain: FingerChain, shape: HandShape, weight: Float) {
        val degrees = shape.curls.getValue(chain.finger)
        chain.joints.forEachIndexed { i, joint ->
            val angle = Math.toRadians(degrees.getOrElse(i) { 0f }.toDouble()).toFloat()
            val rest = rig.bind[joint]
            val closed = Quaternionf().rotationAxis(angle, chain.axis[i])
                .mul(rest.getUnnormalizedRotation(Quaternionf()).normalize())
            val now = locals[joint].getUnnormalizedRotation(Quaternionf()).normalize()
            val position = rest.getTranslation(Vector3f())
            locals[joint].translationRotateScale(position, now.slerp(closed, weight), rest.getScale(Vector3f()))
        }
    }

    fun rotationOf(bone: Int): Quaternionf =
        IkSolvers.globalOf(rig.parents, locals, bone).getUnnormalizedRotation(Quaternionf()).normalize()

    /** Turns [bone] in place by [turn], given in model space. */
    fun turnGlobal(bone: Int, turn: Quaternionf) {
        val global = IkSolvers.globalOf(rig.parents, locals, bone)
        val at = global.getTranslation(Vector3f())
        val parent = rig.parents[bone].let { if (it >= 0) IkSolvers.globalOf(rig.parents, locals, it) else Matrix4f() }
        val turned = Matrix4f().translation(at).rotate(turn).translate(-at.x, -at.y, -at.z).mul(global)
        parent.invert().mul(turned, locals[bone])
    }

    private fun wrapped(angle: Float): Float {
        val turn = (2 * Math.PI).toFloat()
        return when {
            angle > Math.PI -> angle - turn
            angle < -Math.PI -> angle + turn
            else -> angle
        }
    }
}
