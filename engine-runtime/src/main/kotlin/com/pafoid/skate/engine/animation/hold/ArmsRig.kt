package com.pafoid.skate.engine.animation.hold

import com.pafoid.skate.engine.animation.ik.CarrySide
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix3f
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.WeakHashMap

private const val PALM_ALONG = 0.72f
private const val PALM_OUT = 0.26f
private const val DEFAULT_KNUCKLES = 0.1f

/** Reach of the default character's arm, the size every hold is authored for. */
internal const val AUTHORED_REACH = 0.461f

internal enum class Finger(vararg val names: String) {
    THUMB("thumb"), INDEX("index"), MIDDLE("middle"), RING("ring"), PINKY("pinky", "little")
}

/** [axis] is the direction each joint closes around, in the space of that joint's parent. */
internal class FingerChain(val finger: Finger, val joints: IntArray, val axis: List<Vector3f>)

/** One arm, measured on the bind pose. The palm's frame is that of [PalmGrip]. */
@Suppress("LongParameterList") // measured once, by the builder
internal class HandRig(
    val side: CarrySide,
    val upper: Int,
    val lower: Int,
    val hand: Int,
    val reach: Float,
    private val palmPosition: Vector3f,
    private val palmRotation: Quaternionf,
    val restHand: Quaternionf,
    val fingers: List<FingerChain>,
) {
    /** The wrist that brings the palm onto [grip]. */
    fun wristFor(grip: PalmGrip, position: Vector3f, rotation: Quaternionf) {
        rotation.set(grip.rotation).mul(Quaternionf(palmRotation).conjugate()).normalize()
        position.set(grip.position).sub(rotation.transform(Vector3f(palmPosition)))
    }

    /** Where the palm is with the wrist at [hand]. */
    fun palmOf(hand: Matrix4f): PalmGrip {
        val rotation = hand.getUnnormalizedRotation(Quaternionf()).normalize()
        val position = rotation.transform(Vector3f(palmPosition)).add(hand.getTranslation(Vector3f()))
        return PalmGrip(position, rotation.mul(palmRotation))
    }
}

/** The bones a hold moves, found by humanoid name and cached per skeleton. */
internal class ArmsRig private constructor(
    val parents: IntArray,
    val bind: Array<Matrix4f>,
    val chest: Int?,
    val neck: Int?,
    val right: HandRig,
    val left: HandRig,
) {
    val scale: Float = right.reach / AUTHORED_REACH
    val restShoulders: Vector3f = shoulders(bind)

    /** Bones that stay when only the arms show. */
    val armBones: Set<Int> = bind.indices.filter { bone ->
        generateSequence(bone) { parents[it] }.takeWhile { it >= 0 }.any { it == right.upper || it == left.upper }
    }.toSet()

    fun shoulders(locals: Array<Matrix4f>): Vector3f =
        positionOf(locals, right.upper).add(positionOf(locals, left.upper)).mul(0.5f)

    fun positionOf(locals: Array<Matrix4f>, bone: Int): Vector3f =
        IkSolvers.globalOf(parents, locals, bone).getTranslation(Vector3f())

    fun hand(side: CarrySide): HandRig = if (side == CarrySide.RIGHT) right else left

    companion object {
        private val rigs = WeakHashMap<Skeleton, ArmsRig?>()

        /** Null on a skeleton without two humanoid arms. */
        fun of(skeleton: Skeleton): ArmsRig? = synchronized(rigs) {
            if (skeleton !in rigs) rigs[skeleton] = Builder(skeleton).build()
            rigs[skeleton]
        }
    }

    private class Builder(private val skeleton: Skeleton) {
        private val parents = IkPass.parentsOf(skeleton)
        private val bones = skeleton.getAllBones().filter { it.index in 0 until skeleton.boneCount }
        private val bind = Array(skeleton.boneCount) { Matrix4f() }.also { out ->
            bones.forEach { out[it.index].set(it.bindLocalTransform) }
        }

        fun build(): ArmsRig? {
            val right = hand(CarrySide.RIGHT)
            val left = hand(CarrySide.LEFT)
            if (right == null || left == null) return null
            val chest = slot(HumanoidBone.UPPER_CHEST) ?: slot(HumanoidBone.CHEST)
            return ArmsRig(parents, bind, chest, slot(HumanoidBone.NECK), right, left)
        }

        private fun slot(bone: HumanoidBone) = bones.firstOrNull { HumanoidBone.fromName(it.name) == bone }?.index

        private fun global(bone: Int) = IkSolvers.globalOf(parents, bind, bone)

        private fun position(bone: Int) = global(bone).getTranslation(Vector3f())

        private fun rotation(bone: Int) = global(bone).getUnnormalizedRotation(Quaternionf()).normalize()

        @Suppress("ReturnCount") // a rig lacking any of the three bones has no arm
        private fun hand(side: CarrySide): HandRig? {
            val right = side == CarrySide.RIGHT
            val upper = slot(if (right) HumanoidBone.RIGHT_UPPER_ARM else HumanoidBone.LEFT_UPPER_ARM) ?: return null
            val lower = slot(if (right) HumanoidBone.RIGHT_LOWER_ARM else HumanoidBone.LEFT_LOWER_ARM) ?: return null
            val hand = slot(if (right) HumanoidBone.RIGHT_HAND else HumanoidBone.LEFT_HAND) ?: return null
            if (parents[lower] != upper || parents[hand] != lower) return null
            val chains = Finger.entries.associateWith { fingerJoints(hand, it) }.filterValues { it.isNotEmpty() }
            val wrist = position(hand)
            val knuckles = chains[Finger.MIDDLE]?.first()?.let(::position)
                ?: Vector3f(wrist).sub(position(lower)).normalize(DEFAULT_KNUCKLES).add(wrist)
            val along = Vector3f(knuckles).sub(wrist)
            val length = along.length()
            along.normalize()
            val across = across(chains, along)
            val palm = Vector3f(across).cross(along).mul(if (right) 1f else -1f)
            val offset = Vector3f(along).mul(length * PALM_ALONG).add(Vector3f(palm).mul(length * PALM_OUT))
            val rest = rotation(hand)
            val frame = Quaternionf().setFromNormalized(Matrix3f(Vector3f(across).cross(along), across, along))
            val toHand = Quaternionf(rest).conjugate()
            return HandRig(
                side, upper, lower, hand,
                position(upper).distance(position(lower)) + position(lower).distance(wrist),
                toHand.transform(offset), Quaternionf(toHand).mul(frame),
                bind[hand].getUnnormalizedRotation(Quaternionf()).normalize(),
                chains.map { (finger, joints) -> FingerChain(finger, joints, axes(joints, palm)) },
            )
        }

        /** From the little finger to the index, square to the hand; without fingers, the way the character faces. */
        private fun across(chains: Map<Finger, IntArray>, along: Vector3f): Vector3f {
            val index = chains[Finger.INDEX]?.first()
            val pinky = chains[Finger.PINKY]?.first()
            val across =
                if (index != null && pinky != null) position(index).sub(position(pinky)) else Vector3f(0f, 0f, 1f)
            return across.sub(Vector3f(along).mul(across.dot(along))).normalize()
        }

        private fun fingerJoints(hand: Int, finger: Finger): IntArray {
            var bone = bones.firstOrNull { it.index == hand }?.children?.firstOrNull { it.name.names(finger) }
            val joints = ArrayList<Int>()
            while (bone != null && bone.index in bind.indices) {
                if (bone.children.isNotEmpty()) joints += bone.index
                bone = bone.children.firstOrNull()
            }
            return joints.toIntArray()
        }

        private fun String.names(finger: Finger) = lowercase().let { name -> finger.names.any { it in name } }

        private fun axes(joints: IntArray, palm: Vector3f): List<Vector3f> {
            val tip = position(joints.last())
            val along = tip.sub(position(joints.first()))
            if (along.lengthSquared() == 0f) return joints.map { Vector3f(1f, 0f, 0f) }
            val axis = along.normalize().cross(palm, Vector3f()).normalize()
            return joints.map { rotation(parents[it]).conjugate().transform(Vector3f(axis)) }
        }
    }
}
