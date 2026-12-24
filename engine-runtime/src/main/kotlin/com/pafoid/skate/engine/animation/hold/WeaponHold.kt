package com.pafoid.skate.engine.animation.hold

import com.pafoid.skate.engine.animation.ik.CarrySide
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f

/** From the middle of the shoulders, metres, on a character the size of the default one. */
private const val EYE_UP = 0.19f
private const val EYE_AHEAD = 0.09f
private const val REACH_LIMIT = 0.985f
private const val REACH_PASSES = 8

/** From the shoulder, metres: elbows point down and a little out. */
private val ELBOW = Vector3f(0.22f, -0.5f, 0f)

/**
 * Holds something in front of the eyes with both arms. It places the object from the eye, then solves the arms onto
 * the object's grips, so the hands are on it whatever the animation under it does. An object out of reach comes
 * closer. Pure: pose in, pose out.
 */
class WeaponHold {
    /** 0 leaves the animation alone. */
    var weight = 0f

    /** The left arm's share of [weight]. */
    var supportWeight = 0f

    /** The eye stays where the bind pose has it, over the shoulders, so the animation does not sway the view. */
    var firstPerson = false

    /** Degrees, + down. */
    var aimPitch = 0f

    /** Degrees the chest turns to bring the left shoulder forward. */
    var blade = 0f

    /** The right palm from the eye: +Z ahead, +X to the left, +Y up. */
    val position = Vector3f()

    /** The object's own orientation from the eye. */
    val rotation = Quaternionf()

    /** On the object. */
    var main = PalmGrip()
    var support = PalmGrip()
    var mainShape = HandShape.TRIGGER
    var supportShape = HandShape.GRIP

    /** The object in model space, as last solved. */
    val placed = Matrix4f()

    /** The eye in the bind pose, in [firstPerson] the point the camera looks from. */
    fun restEye(skeleton: Skeleton): Vector3f? = ArmsRig.of(skeleton)?.let { eye(it, it.restShoulders) }

    /** Returns false when nothing changed: no weight, or no humanoid arms. */
    fun apply(skeleton: Skeleton, locals: Array<Matrix4f>): Boolean {
        val rig = ArmsRig.of(skeleton)?.takeIf { weight > 0f && it.bind.size <= locals.size } ?: return false
        turnChest(rig, locals)
        val eye = eye(rig, if (firstPerson) rig.restShoulders else rig.shoulders(locals))
        val pitch = Math.toRadians(aimPitch.toDouble()).toFloat()
        placed.translation(eye).rotateX(pitch).translate(Vector3f(position).mul(rig.scale)).rotate(rotation)
            .translate(-main.position.x, -main.position.y, -main.position.z)
        bringIntoReach(rig, locals)
        hold(rig, rig.right, locals, main, mainShape, weight)
        if (supportWeight > 0f) hold(rig, rig.left, locals, support, supportShape, weight * supportWeight)
        return true
    }

    /** Where the palm of one hand is in a finished pose, given its bones in model space. */
    fun palm(skeleton: Skeleton, globals: Array<Matrix4f>, side: CarrySide): PalmGrip? =
        ArmsRig.of(skeleton)?.hand(side)?.let { hand -> globals.getOrNull(hand.hand)?.let(hand::palmOf) }

    /** Puts the object in the right hand of a finished pose (a ragdoll's), given its bones in model space. */
    fun followHand(skeleton: Skeleton, globals: Array<Matrix4f>) {
        val palm = palm(skeleton, globals, CarrySide.RIGHT) ?: return
        placed.translationRotate(palm.position, palm.rotation)
            .rotate(Quaternionf(main.rotation).conjugate())
            .translate(-main.position.x, -main.position.y, -main.position.z)
    }

    private fun eye(rig: ArmsRig, shoulders: Vector3f): Vector3f =
        Vector3f(shoulders).add(0f, EYE_UP * rig.scale, if (firstPerson) 0f else EYE_AHEAD * rig.scale)

    private fun turnChest(rig: ArmsRig, locals: Array<Matrix4f>) {
        val chest = rig.chest ?: return
        if (blade == 0f) return
        val posing = ArmPosing(rig, locals)
        val turn = Quaternionf().rotationY(-Math.toRadians((blade * weight).toDouble()).toFloat())
        val face = rig.neck?.let(posing::rotationOf)
        posing.turnGlobal(chest, turn)
        if (face != null) {
            val now = posing.rotationOf(rig.neck)
            posing.turnGlobal(rig.neck, face.mul(now.conjugate()))
        }
    }

    private fun bringIntoReach(rig: ArmsRig, locals: Array<Matrix4f>) {
        val shoulders = listOf(rig.right to main, rig.left to support)
            .filter { (hand, _) -> hand.side == CarrySide.RIGHT || supportWeight > 0f }
            .map { (hand, grip) -> Triple(hand, grip, rig.positionOf(locals, hand.upper)) }
        val wrist = Vector3f()
        repeat(REACH_PASSES) {
            for ((hand, grip, shoulder) in shoulders) {
                hand.wristFor(grip.on(placed), wrist, Quaternionf())
                val excess = wrist.distance(shoulder) - hand.reach * REACH_LIMIT
                if (excess > 0f) {
                    val back = Vector3f(shoulder).sub(wrist).normalize(excess)
                    placed.translateLocal(back.x, back.y, back.z)
                }
            }
        }
    }

    @Suppress("LongParameterList") // one arm's whole job
    private fun hold(
        rig: ArmsRig, hand: HandRig, locals: Array<Matrix4f>, grip: PalmGrip, shape: HandShape, weight: Float,
    ) {
        val wrist = Vector3f()
        val turn = Quaternionf()
        hand.wristFor(grip.on(placed), wrist, turn)
        val out = if (hand.side == CarrySide.RIGHT) -1f else 1f
        val pole = Vector3f(ELBOW).mul(out, 1f, 1f).mul(rig.scale).add(rig.positionOf(locals, hand.upper))
        IkSolvers.solveTwoBone(rig.parents, locals, hand.upper, hand.lower, hand.hand, wrist, pole, weight, turn)
        val posing = ArmPosing(rig, locals)
        posing.rollForearm(hand, weight)
        hand.fingers.forEach { posing.curl(it, shape, weight) }
    }
}
