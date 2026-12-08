package com.pafoid.skate.engine.animation.ik

import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.WeakHashMap

/** The arm that holds a carried object. */
enum class CarrySide { LEFT, RIGHT;
    companion object {
        /** The side of a hand socket name (`leftHand`, `rightHand`); null for any other socket (nothing to hold). */
        fun ofSocket(socket: String): CarrySide? = when {
            socket.equals("rightHand", ignoreCase = true) -> RIGHT
            socket.equals("leftHand", ignoreCase = true) -> LEFT
            else -> null
        }
    }
}

/**
 * The arm holding a carried object (GPL-29 §6B: a recalled board in the hand), on top of the clip. Pure: local
 * transforms in, local transforms out.
 *
 * The hand goes to a grip beside the hip ([GRIP], in the character's model space at rest, mirrored for the left side)
 * that turns and moves with the hips. So it stays at the side while the clip walks, and lies along the body while it
 * swims pitched. A two-bone solve moves the upper arm and forearm with the elbow toward the back, and the wrist is
 * straightened. Only that arm changes: the other arm, the shoulder and the rest of the body keep the clip.
 */
object CarryArm {
    /**
     * The right hand's grip from the hips at rest (m, model space: +Z forward, +Y up, the right side at -X): just
     * above the hip, within reach of an arm hanging slightly bent (James: 0.46 m from shoulder to wrist).
     */
    val GRIP = Vector3f(-0.25f, 0.10f, 0.06f)

    /** Where the elbow points, from the grip (m, same frame): back and a little out. */
    private val POLE = Vector3f(-0.15f, 0.25f, -0.45f)

    private class Rig(val hips: Int, val arm: Int, val forearm: Int, val hand: Int, val hipsRest: Quaternionf, val handRest: Quaternionf)

    private val rigs = WeakHashMap<Skeleton, Map<CarrySide, Rig?>>()

    /**
     * Turns [side]'s arm in [locals] (bone index order of [skeleton]) toward its grip, blended by [weight] (0..1).
     * Returns false when nothing changed (no weight, or a skeleton without that arm).
     */
    fun apply(skeleton: Skeleton, locals: Array<Matrix4f>, side: CarrySide, weight: Float): Boolean {
        val w = weight.coerceIn(0f, 1f)
        if (w <= 0f) return false
        val rig = rig(skeleton, side) ?: return false
        if (maxOf(rig.hips, rig.arm, rig.forearm, rig.hand) >= locals.size) return false
        val parents = IkPass.parentsOf(skeleton)
        val target = grip(skeleton, locals, side) ?: return false
        val pole = frame(parents, locals, rig).transform(Vector3f(POLE).mul(mirror(side), 1f, 1f)).add(target)
        val handBefore = Quaternionf()
        locals[rig.hand].getUnnormalizedRotation(handBefore).normalize()
        // The wrist straight, as at rest, blended by the weight like the arm.
        val scale = locals[rig.hand].getScale(Vector3f())
        val translation = locals[rig.hand].getTranslation(Vector3f())
        locals[rig.hand].translationRotateScale(translation, Quaternionf(handBefore).slerp(rig.handRest, w), scale)
        return IkSolvers.solveTwoBone(parents, locals, rig.arm, rig.forearm, rig.hand, target, pole, w)
    }

    /** [side]'s grip in model space for the pose in [locals]: beside the hip, turning with the hips. Null without the bones. */
    fun grip(skeleton: Skeleton, locals: Array<Matrix4f>, side: CarrySide, out: Vector3f = Vector3f()): Vector3f? {
        val rig = rig(skeleton, side) ?: return null
        val parents = IkPass.parentsOf(skeleton)
        val hips = IkSolvers.globalOf(parents, locals, rig.hips)
        return frame(parents, locals, rig).transform(out.set(GRIP).mul(mirror(side), 1f, 1f)).add(hips.getTranslation(Vector3f()))
    }

    private fun mirror(side: CarrySide) = if (side == CarrySide.RIGHT) 1f else -1f

    /** The hips' turn from rest, as a rotation of model-space offsets. */
    private fun frame(parents: IntArray, locals: Array<Matrix4f>, rig: Rig): Quaternionf {
        val now = IkSolvers.globalOf(parents, locals, rig.hips).getUnnormalizedRotation(Quaternionf()).normalize()
        return now.mul(Quaternionf(rig.hipsRest).invert())
    }

    private fun rig(skeleton: Skeleton, side: CarrySide): Rig? = synchronized(rigs) {
        rigs.getOrPut(skeleton) { CarrySide.entries.associateWith { build(skeleton, it) } }[side]
    }

    private fun build(skeleton: Skeleton, side: CarrySide): Rig? {
        val bones = skeleton.getAllBones()
        fun slot(b: HumanoidBone) = bones.firstOrNull { HumanoidBone.fromName(it.name) == b }?.index
        val hips = slot(HumanoidBone.HIPS) ?: return null
        val (a, f, h) = if (side == CarrySide.RIGHT) Triple(HumanoidBone.RIGHT_UPPER_ARM, HumanoidBone.RIGHT_LOWER_ARM, HumanoidBone.RIGHT_HAND)
            else Triple(HumanoidBone.LEFT_UPPER_ARM, HumanoidBone.LEFT_LOWER_ARM, HumanoidBone.LEFT_HAND)
        val arm = slot(a) ?: return null
        val forearm = slot(f) ?: return null
        val hand = slot(h) ?: return null
        val parents = IkPass.parentsOf(skeleton)
        if (parents[forearm] != arm || parents[hand] != forearm) return null
        val rest = Array(skeleton.boneCount) { Matrix4f() }
        for (b in bones) if (b.index in rest.indices) rest[b.index].set(b.bindLocalTransform)
        val hipsRest = IkSolvers.globalOf(parents, rest, hips).getUnnormalizedRotation(Quaternionf()).normalize()
        val handRest = rest[hand].getUnnormalizedRotation(Quaternionf()).normalize()
        return Rig(hips, arm, forearm, hand, hipsRest, handRest)
    }
}
