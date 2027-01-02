package com.pafoid.skate.engine.animation.ik

import com.pafoid.skate.engine.animation.hold.HandShape
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f

enum class IkSpace { WORLD, MODEL }

/** Gameplay updates the target each frame; animation solves it. */
class TwoBoneIkConstraint(
    val rootBone: String,
    val midBone: String,
    val endBone: String,
    val target: Vector3f = Vector3f(),
    /** Bend hint (knee/elbow direction). */
    var pole: Vector3f? = null,
    var weight: Float = 0f,
    var space: IkSpace = IkSpace.WORLD,
    var endRotation: Quaternionf? = null,
    var endRotationWeight: Float = 1f,
    /**
     * [target] is an offset added to the end bone's animated position, so the chain keeps the animation's motion and
     * only shifts it (lift a foot onto a step without cancelling the stride).
     */
    var relative: Boolean = false,
    /** Null: no roll. */
    var endNormal: Vector3f? = null,
    var endNormalWeight: Float = 1f,
    var maxRollDegrees: Float = 35f,
    /** Fraction of the chain's length; 0 locks straight at full reach. */
    var softness: Float = 0f,
) {
    /** Where the middle joint points, from the pose before the solve and the goal, in model space. [pole] wins. */
    internal var bend: ((parents: IntArray, locals: Array<Matrix4f>, target: Vector3f) -> Vector3f)? = null

    /** An arm: the fingers close around what the hand holds. Null: they stay as in the clip. */
    var handShape: HandShape? = null

    /** Model space, written by `IkPass` on each solve of a [relative] constraint. */
    val sourceEnd = Vector3f()

    /** The end bone's own axis that [endNormal] aims, in its frame. Null: the bone turns as if it stood upright. */
    var endUp: Vector3f? = null
}

/**
 * Applied before every [TwoBoneIkConstraint], so the legs reach from where the pelvis lands. With a [target], the
 * offset is the way from the animated bone to [target], at most [maxDistance] long.
 */
class BoneOffsetConstraint(
    val bone: String,
    val offset: Vector3f = Vector3f(),
    var weight: Float = 0f,
    var space: IkSpace = IkSpace.WORLD,
    /** Null moves the bone by [offset]. */
    var target: Vector3f? = null,
    /** Metres, model space. */
    var maxDistance: Float = Float.POSITIVE_INFINITY,
)

class LookAtConstraint(
    val bone: String,
    val target: Vector3f = Vector3f(),
    var weight: Float = 0f,
    var space: IkSpace = IkSpace.WORLD,
    val axis: Vector3f = Vector3f(0f, 0f, 1f),
    var maxAngleDegrees: Float = 70f,
) {
    internal val turn = LookTurn()
}

/** FABRIK. [falloff] under 1 keeps the bones near the root stiffer. */
class ChainIkConstraint(
    val bones: List<String>,
    val target: Vector3f = Vector3f(),
    var weight: Float = 0f,
    var space: IkSpace = IkSpace.WORLD,
    var maxBendDegrees: Float = 40f,
    var falloff: Float = 0.8f,
    var iterations: Int = 12,
)

/** Root first; one total cone. */
class LookSpreadConstraint(
    val bones: List<String>,
    val shares: List<Float> = emptyList(),
    val target: Vector3f = Vector3f(),
    var weight: Float = 0f,
    var space: IkSpace = IkSpace.WORLD,
    val axis: Vector3f = Vector3f(0f, 0f, 1f),
    var maxAngleDegrees: Float = 70f,
)

/** Not serialized; gameplay registers constraints at spawn. */
class IkRig {
    val twoBone = mutableListOf<TwoBoneIkConstraint>()
    val lookAt = mutableListOf<LookAtConstraint>()
    val boneOffsets = mutableListOf<BoneOffsetConstraint>()
    val chains = mutableListOf<ChainIkConstraint>()
    val lookSpreads = mutableListOf<LookSpreadConstraint>()

    /** Kept so a pose that was not re-evaluated is not corrected twice. */
    internal var basePose: Array<Matrix4f>? = null

    /** Null when no constraint was active (the pose is then IK-free). */
    val sourcePose: Array<Matrix4f>? get() = basePose

    val isActive: Boolean
        get() = twoBone.any { it.weight > 0f } || boneOffsets.any { it.weight > 0f } ||
            lookAt.any { it.weight > 0f || it.turn.shows } ||
            chains.any { it.weight > 0f } || lookSpreads.any { it.weight > 0f }

    fun addTwoBone(constraint: TwoBoneIkConstraint) = constraint.also { twoBone += it }
    fun addBoneOffset(constraint: BoneOffsetConstraint) = constraint.also { boneOffsets += it }
    fun addLookAt(constraint: LookAtConstraint) = constraint.also { lookAt += it }
    fun addChain(constraint: ChainIkConstraint) = constraint.also { chains += it }
}
