package com.pafoid.skate.engine.animation.ik

import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI
import org.joml.Vector3fc

/** Applies an [IkRig] to a local pose. Pure: no scene or GL access. */
object IkPass {
    private val parentCache = java.util.WeakHashMap<Skeleton, IntArray>()

    fun parentsOf(skeleton: Skeleton): IntArray = synchronized(parentCache) {
        parentCache.getOrPut(skeleton) {
            IntArray(skeleton.boneCount) { -1 }.also { out ->
                fun walk(bone: Bone) {
                    for (child in bone.children) {
                        if (bone.index in out.indices && child.index in out.indices) out[child.index] = bone.index
                        walk(child)
                    }
                }
                walk(skeleton.rootBone)
            }
        }
    }

    /**
     * Frame entry point. When [sourceFresh] is false the locals still hold last frame's IK result, so the
     * saved pre-IK pose is restored first; this keeps partial weights from compounding on a static pose.
     */
    fun run(rig: IkRig, skeleton: Skeleton, locals: Array<Matrix4f>, worldToModel: Matrix4f?, sourceFresh: Boolean): Int {
        val saved = rig.basePose
        if (!sourceFresh && saved != null && saved.size == locals.size) {
            for (i in locals.indices) locals[i].set(saved[i])
        }
        if (!rig.isActive) {
            rig.basePose = null
            return 0
        }
        val base = saved?.takeIf { it.size == locals.size } ?: Array(locals.size) { Matrix4f() }
        for (i in locals.indices) base[i].set(locals[i])
        rig.basePose = base
        return apply(rig, skeleton, locals, worldToModel)
    }

    /**
     * Solves every active constraint in [rig], modifying [locals] in place.
     * [worldToModel] converts WORLD-space targets into the skeleton's model space (null = identity).
     * Returns the number of constraints that were solved.
     */
    fun apply(rig: IkRig, skeleton: Skeleton, locals: Array<Matrix4f>, worldToModel: Matrix4f? = null): Int {
        if (!rig.isActive) return 0
        val parents = parentsOf(skeleton)
        var solved = 0

        // Relative targets follow the animated end bone: read it before any bone moves.
        for (c in rig.twoBone) {
            if (!c.relative || c.weight <= 0f) continue
            val end = skeleton.getBoneByName(c.endBone)?.index ?: continue
            IkSolvers.globalOf(parents, locals, end).getTranslation(c.sourceEnd)
        }

        for (c in rig.boneOffsets) {
            if (c.weight <= 0f) continue
            val bone = skeleton.getBoneByName(c.bone)?.index ?: continue
            val goal = c.target
            val offset = if (goal == null) toModelDirection(c.offset, c.space, worldToModel) else {
                val way = toModel(goal, c.space, worldToModel).sub(IkSolvers.globalOf(parents, locals, bone).getTranslation(Vector3f()))
                if (way.length() > c.maxDistance) way.normalize(c.maxDistance.coerceAtLeast(0f)) else way
            }
            offset.mul(c.weight)
            // A local translation is in the parent's space.
            val parent = parents[bone]
            if (parent >= 0) IkSolvers.globalOf(parents, locals, parent).invert().transformDirection(offset)
            val local = locals[bone]
            local.setTranslation(local.m30() + offset.x, local.m31() + offset.y, local.m32() + offset.z)
            solved++
        }

        for (c in rig.twoBone) {
            if (c.weight <= 0f) continue
            val root = skeleton.getBoneByName(c.rootBone)?.index ?: continue
            val mid = skeleton.getBoneByName(c.midBone)?.index ?: continue
            val end = skeleton.getBoneByName(c.endBone)?.index ?: continue
            if (parents[mid] != root || parents[end] != mid) continue
            val target = if (c.relative) Vector3f(c.sourceEnd).add(toModelDirection(c.target, c.space, worldToModel))
            else toModel(c.target, c.space, worldToModel)
            val pole = c.pole?.let { toModel(it, c.space, worldToModel) }
            val rotation = c.endRotation?.let { toModel(it, c.space, worldToModel) }
            if (IkSolvers.solveTwoBone(parents, locals, root, mid, end, target, pole, c.weight, rotation, c.endRotationWeight, c.softness)) solved++
            c.endNormal?.let { n ->
                val up = toModelDirection(WORLD_UP, c.space, worldToModel)
                val normal = toModelDirection(n, c.space, worldToModel)
                val maxRoll = Math.toRadians(c.maxRollDegrees.toDouble()).toFloat().coerceIn(0f, PI.toFloat())
                IkSolvers.solveFootRoll(parents, locals, end, up, normal, c.weight * c.endNormalWeight, maxRoll)
            }
        }

        for (c in rig.chains) {
            if (c.weight <= 0f) continue
            val bones = c.bones.map { skeleton.getBoneByName(it)?.index ?: return@map -1 }
            if (bones.size < 2 || -1 in bones || bones.zipWithNext().any { (a, b) -> parents[b] != a }) continue
            val maxBend = Math.toRadians(c.maxBendDegrees.toDouble()).toFloat().coerceIn(0f, PI.toFloat())
            if (IkSolvers.solveChain(parents, locals, bones.toIntArray(), toModel(c.target, c.space, worldToModel), c.weight, maxBend, c.falloff, c.iterations)) solved++
        }

        for (c in rig.lookAt) {
            if (c.weight <= 0f) continue
            val bone = skeleton.getBoneByName(c.bone)?.index ?: continue
            val target = toModel(c.target, c.space, worldToModel)
            val maxAngle = Math.toRadians(c.maxAngleDegrees.toDouble()).toFloat().coerceIn(0f, PI.toFloat())
            if (IkSolvers.solveLookAt(parents, locals, bone, c.axis, target, c.weight, maxAngle)) solved++
        }

        for (c in rig.lookSpreads) {
            if (c.weight <= 0f) continue
            val bones = c.bones.map { skeleton.getBoneByName(it)?.index ?: -1 }
            if (bones.isEmpty() || -1 in bones) continue
            val maxAngle = Math.toRadians(c.maxAngleDegrees.toDouble()).toFloat().coerceIn(0f, PI.toFloat())
            val target = toModel(c.target, c.space, worldToModel)
            if (IkSolvers.solveLookSpread(parents, locals, bones.toIntArray(), c.shares.toFloatArray(), c.axis, target, c.weight, maxAngle)) solved++
        }
        return solved
    }

    private fun toModel(p: Vector3f, space: IkSpace, worldToModel: Matrix4f?): Vector3f =
        if (space == IkSpace.WORLD && worldToModel != null) worldToModel.transformPosition(Vector3f(p)) else Vector3f(p)

    private fun toModelDirection(d: Vector3fc, space: IkSpace, worldToModel: Matrix4f?): Vector3f =
        if (space == IkSpace.WORLD && worldToModel != null) worldToModel.transformDirection(Vector3f(d)) else Vector3f(d)

    private fun toModel(q: Quaternionf, space: IkSpace, worldToModel: Matrix4f?): Quaternionf =
        if (space == IkSpace.WORLD && worldToModel != null) {
            worldToModel.getUnnormalizedRotation(Quaternionf()).normalize().mul(q).normalize()
        } else Quaternionf(q)
}
