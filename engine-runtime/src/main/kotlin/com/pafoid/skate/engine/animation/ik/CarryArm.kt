package com.pafoid.skate.engine.animation.ik

import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.WeakHashMap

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
 * The hand goes to a grip beside the hip that turns and moves with the hips, so it stays at the side while the clip
 * walks and lies along the body while it swims pitched. Only that arm changes; the wrist is straightened.
 */
object CarryArm {
    /** Right hand, model space at rest (+Z forward, +Y up, right at -X), metres: within reach of a slightly bent arm. */
    val GRIP = Vector3f(-0.25f, 0.10f, 0.06f)

    /** From the grip, metres: back and a little out. */
    private val POLE = Vector3f(-0.15f, 0.25f, -0.45f)

    private class Rig(val hips: Int, val arm: Int, val forearm: Int, val hand: Int, val hipsRest: Quaternionf, val handRest: Quaternionf)

    private val rigs = WeakHashMap<Skeleton, Map<CarrySide, Rig?>>()

    /** Returns false when nothing changed (no weight, or a skeleton without that arm). */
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
        val scale = locals[rig.hand].getScale(Vector3f())
        val translation = locals[rig.hand].getTranslation(Vector3f())
        locals[rig.hand].translationRotateScale(translation, Quaternionf(handBefore).slerp(rig.handRest, w), scale)
        return IkSolvers.solveTwoBone(parents, locals, rig.arm, rig.forearm, rig.hand, target, pole, w)
    }

    /** Null without the bones. */
    fun grip(skeleton: Skeleton, locals: Array<Matrix4f>, side: CarrySide, out: Vector3f = Vector3f()): Vector3f? {
        val rig = rig(skeleton, side) ?: return null
        val parents = IkPass.parentsOf(skeleton)
        val hips = IkSolvers.globalOf(parents, locals, rig.hips)
        return frame(parents, locals, rig).transform(out.set(GRIP).mul(mirror(side), 1f, 1f)).add(hips.getTranslation(Vector3f()))
    }

    private fun mirror(side: CarrySide) = if (side == CarrySide.RIGHT) 1f else -1f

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
