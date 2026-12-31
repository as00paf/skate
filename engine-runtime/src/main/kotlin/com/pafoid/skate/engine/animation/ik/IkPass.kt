package com.pafoid.skate.engine.animation.ik

import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.joml.Vector3fc
import java.util.WeakHashMap
import kotlin.math.PI

/** Pure: no scene or GL access. */
object IkPass {
    private val parentCache = WeakHashMap<Skeleton, IntArray>()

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
     * When [sourceFresh] is false the locals still hold last frame's IK result, so the saved pre-IK pose is restored
     * first; this keeps partial weights from compounding on a static pose.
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

    /** [worldToModel] null is identity. Returns the number of constraints solved. */
    fun apply(rig: IkRig, skeleton: Skeleton, locals: Array<Matrix4f>, worldToModel: Matrix4f? = null): Int {
        if (!rig.isActive) return 0
        val parents = parentsOf(skeleton)
        var solved = 0

        for (c in rig.twoBone) {
            if (!c.relative || c.weight <= 0f) continue
            val end = skeleton.getBoneByName(c.endBone)?.index ?: continue
            IkSolvers.globalOf(parents, locals, end).getTranslation(c.sourceEnd)
        }

        for (c in rig.boneOffsets) if (moveBone(c, skeleton, parents, locals, worldToModel)) solved++

        for (c in rig.chains) {
            if (c.weight <= 0f) continue
            val bones = c.bones.map { skeleton.getBoneByName(it)?.index ?: return@map -1 }
            if (bones.size < 2 || -1 in bones || bones.zipWithNext().any { (a, b) -> parents[b] != a }) continue
            val maxBend = Math.toRadians(c.maxBendDegrees.toDouble()).toFloat().coerceIn(0f, PI.toFloat())
            if (IkSolvers.solveChain(parents, locals, bones.toIntArray(), toModel(c.target, c.space, worldToModel), c.weight, maxBend, c.falloff, c.iterations)) solved++
        }

        for (c in rig.twoBone) if (solveTwoBone(c, skeleton, parents, locals, worldToModel)) solved++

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

    private fun moveBone(
        c: BoneOffsetConstraint, skeleton: Skeleton, parents: IntArray, locals: Array<Matrix4f>,
        worldToModel: Matrix4f?,
    ): Boolean {
        val bone = skeleton.getBoneByName(c.bone)?.index?.takeIf { c.weight > 0f } ?: return false
        val goal = c.target
        val offset = if (goal == null) {
            toModelDirection(c.offset, c.space, worldToModel)
        } else {
            val from = IkSolvers.globalOf(parents, locals, bone).getTranslation(Vector3f())
            val way = toModel(goal, c.space, worldToModel).sub(from)
            if (way.length() > c.maxDistance) way.normalize(c.maxDistance.coerceAtLeast(0f)) else way
        }
        offset.mul(c.weight)
        val parent = parents[bone]
        if (parent >= 0) IkSolvers.globalOf(parents, locals, parent).invert().transformDirection(offset)
        val local = locals[bone]
        local.setTranslation(local.m30() + offset.x, local.m31() + offset.y, local.m32() + offset.z)
        return true
    }

    /**
     * Solves the [limbs] of the last [run] again from its pre-IK pose, with every constraint [rig] has on them: their
     * targets moved after it. The bone of [offset] is moved again before them. Does nothing when that run solved no IK.
     */
    @Suppress("LongParameterList")
    fun solveAgain(
        rig: IkRig,
        skeleton: Skeleton,
        locals: Array<Matrix4f>,
        worldToModel: Matrix4f?,
        limbs: List<TwoBoneIkConstraint>,
        offset: BoneOffsetConstraint? = null,
    ): Boolean {
        val base = rig.basePose?.takeIf { it.size == locals.size } ?: return false
        val bones = limbs.flatMap { listOf(it.rootBone, it.midBone, it.endBone) } + listOfNotNull(offset?.bone)
        bones.distinct().forEach { name ->
            skeleton.getBoneByName(name)?.index?.let { locals[it].set(base[it]) }
        }
        val ends = limbs.map { it.endBone }
        val parents = parentsOf(skeleton)
        rig.boneOffsets.forEach { if (it.bone == offset?.bone) moveBone(it, skeleton, parents, locals, worldToModel) }
        rig.twoBone.forEach { if (it.endBone in ends) solveTwoBone(it, skeleton, parents, locals, worldToModel) }
        return true
    }

    private fun solveTwoBone(
        c: TwoBoneIkConstraint, skeleton: Skeleton, parents: IntArray, locals: Array<Matrix4f>, worldToModel: Matrix4f?,
    ): Boolean {
        val joints = if (c.weight > 0f) jointsOf(c, skeleton, parents) else null
        val (root, mid, end) = joints ?: return false
        val target = if (c.relative) {
            Vector3f(c.sourceEnd).add(toModelDirection(c.target, c.space, worldToModel))
        } else {
            toModel(c.target, c.space, worldToModel)
        }
        val pole = c.pole?.let { toModel(it, c.space, worldToModel) }
        val rotation = c.endRotation?.let { toModel(it, c.space, worldToModel) }
        val solved = IkSolvers.solveTwoBone(
            parents, locals, root, mid, end, target, pole, c.weight, rotation, c.endRotationWeight, c.softness,
        )
        c.endNormal?.let { n ->
            val up = c.endUp?.let { IkSolvers.globalOf(parents, locals, end).transformDirection(Vector3f(it)) }
                ?: toModelDirection(WORLD_UP, c.space, worldToModel)
            val normal = toModelDirection(n, c.space, worldToModel)
            val maxRoll = Math.toRadians(c.maxRollDegrees.toDouble()).toFloat().coerceIn(0f, PI.toFloat())
            IkSolvers.solveFootRoll(parents, locals, end, up, normal, c.weight * c.endNormalWeight, maxRoll)
        }
        return solved
    }

    /** Null when the rig lacks a bone or they are not a chain. */
    private fun jointsOf(c: TwoBoneIkConstraint, skeleton: Skeleton, parents: IntArray): List<Int>? =
        listOf(c.rootBone, c.midBone, c.endBone).mapNotNull { skeleton.getBoneByName(it)?.index }
            .takeIf { it.size == 3 && it.zipWithNext().all { (parent, bone) -> parents[bone] == parent } }

    private fun toModel(p: Vector3f, space: IkSpace, worldToModel: Matrix4f?): Vector3f =
        if (space == IkSpace.WORLD && worldToModel != null) worldToModel.transformPosition(Vector3f(p)) else Vector3f(p)

    private fun toModelDirection(d: Vector3fc, space: IkSpace, worldToModel: Matrix4f?): Vector3f =
        if (space == IkSpace.WORLD && worldToModel != null) worldToModel.transformDirection(Vector3f(d)) else Vector3f(d)

    private fun toModel(q: Quaternionf, space: IkSpace, worldToModel: Matrix4f?): Quaternionf =
        if (space == IkSpace.WORLD && worldToModel != null) {
            worldToModel.getUnnormalizedRotation(Quaternionf()).normalize().mul(q).normalize()
        } else Quaternionf(q)
}
