package com.pafoid.skate.engine.animation.ik

import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.ecs.components.IkChainDef
import com.pafoid.skate.engine.ecs.components.IkChainKind
import com.pafoid.skate.engine.ecs.components.IkSetup
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f

sealed interface ResolvedChain {
    data class Bones(val names: List<String>) : ResolvedChain
    data class Problem(val reason: String) : ResolvedChain
}

object IkChains {
    /** LIMB exactly 3, HIPS exactly 1, CHAIN at least 2 (start and end), LOOK at least 1. */
    fun bonesNeeded(kind: IkChainKind) = when (kind) {
        IkChainKind.LIMB -> 3
        IkChainKind.CHAIN -> 2
        IkChainKind.LOOK, IkChainKind.HIPS -> 1
    }

    private fun exact(kind: IkChainKind) = kind == IkChainKind.LIMB || kind == IkChainKind.HIPS

    fun resolve(def: IkChainDef, skeleton: Skeleton): ResolvedChain {
        val names = if (def.boneNames.isNotEmpty()) def.boneNames else {
            if (def.slots.isEmpty()) return ResolvedChain.Problem("'${def.name}' has no bones")
            val all = (0 until skeleton.boneCount).mapNotNull { skeleton.bones[it]?.name }
            def.slots.map { slot -> all.firstOrNull { HumanoidBone.fromName(it) == slot } ?: return ResolvedChain.Problem("'${def.name}': no ${slot.name} bone on this rig") }
        }
        val needed = bonesNeeded(def.kind)
        if (exact(def.kind) && names.size != needed || names.size < needed) {
            return ResolvedChain.Problem("'${def.name}': a ${def.kind.name} chain needs ${if (exact(def.kind)) "$needed" else "$needed or more"} bones, has ${names.size}")
        }
        val indices = names.map {
            skeleton.getBoneByName(it)?.index ?: return ResolvedChain.Problem("'${def.name}': no bone named '$it'")
        }
        if (def.kind == IkChainKind.CHAIN) return fillChain(def, indices, skeleton)
        if (def.kind == IkChainKind.LIMB) {
            val parents = IkPass.parentsOf(skeleton)
            val (root, mid, end) = indices
            if (parents[mid] != root || parents[end] != mid) return ResolvedChain.Problem("'${def.name}': ${names.joinToString(" > ")} is not a parent-child chain")
        }
        return ResolvedChain.Bones(names)
    }

    /** [IkChainDef.axis] (character space, bind pose) in [bone]'s own space, as the look solver takes it. */
    fun lookAxisOnBone(def: IkChainDef, skeleton: Skeleton, bone: Int): Vector3f {
        val axis = Vector3f(def.axis)
        val bind = Array(skeleton.boneCount) { skeleton.bones[it]?.bindLocalTransform ?: Matrix4f() }
        val rotation = IkSolvers.globalOf(IkPass.parentsOf(skeleton), bind, bone).getNormalizedRotation(Quaternionf())
        return rotation.invert().transform(axis)
    }

    /** Root first; a problem when a bone is not under the one before. */
    private fun fillChain(def: IkChainDef, indices: List<Int>, skeleton: Skeleton): ResolvedChain {
        val parents = IkPass.parentsOf(skeleton)
        val out = arrayListOf(indices.first())
        for ((from, to) in indices.zipWithNext()) {
            val between = ArrayList<Int>()
            var b = to
            while (b >= 0 && b != from) { between += b; b = parents[b] }
            if (b != from) return ResolvedChain.Problem("'${def.name}': ${skeleton.bones[to]?.name} is not under ${skeleton.bones[from]?.name}")
            out += between.asReversed()
        }
        return ResolvedChain.Bones(out.map { checkNotNull(skeleton.bones[it]) { "no bone at index $it" }.name })
    }
}

/** Leaves constraints added by code alone. Pure: the caller resolves target names to world matrices. */
class IkSetupBinder {
    private class Bound(
        val def: IkChainDef,
        val limb: TwoBoneIkConstraint? = null,
        val look: LookAtConstraint? = null,
        val hips: BoneOffsetConstraint? = null,
        val chain: ChainIkConstraint? = null,
    ) {
        var weight = 0f
        var hasTarget = false
    }

    private var builtFor: Pair<List<IkChainDef>, Skeleton>? = null
    private val bound = ArrayList<Bound>()

    /** Whether a chain has any weight on the pose. */
    val isActive: Boolean
        get() = bound.any { b ->
            maxOf(b.limb?.weight ?: 0f, b.look?.weight ?: 0f, maxOf(b.hips?.weight ?: 0f, b.chain?.weight ?: 0f)) > 0f
        }

    /**
     * [targets] gives an object's world matrix by name. [stateWeight] (state weight times clip curve) multiplies after
     * this chain's own ramp, except for a goal that is [IkGoal.atOnce].
     */
    fun update(
        setup: IkSetup,
        skeleton: Skeleton,
        rig: IkRig,
        dt: Float,
        stateWeight: (String) -> Float = { 1f },
        targets: (String) -> Matrix4f?,
    ): List<String> {
        if (builtFor?.first != setup.chains || builtFor?.second !== skeleton) rebuild(setup, skeleton, rig)
        val position = Vector3f()
        for (b in bound) {
            val def = b.def
            val goal = def.goal.takeIf { it.isNotBlank() }?.let { setup.goals[it] }
            val target = if (goal == null) def.target.takeIf { it.isNotBlank() }?.let(targets) else null
            val rotation: Quaternionf? = when {
                goal != null -> goal.rotation
                target != null -> target.getUnnormalizedRotation(Quaternionf()).normalize()
                else -> null
            }
            when {
                goal != null -> position.set(goal.position)
                target != null -> target.getTranslation(position)
            }
            val found = goal != null || target != null
            if (found) {
                b.hasTarget = true
                b.limb?.let { c ->
                    c.target.set(position)
                    c.endRotation = if (def.alignRotation) rotation else null
                    c.handShape = goal?.handShape
                    c.pole = goal?.pole
                        ?: def.pole.takeIf { it.isNotBlank() }?.let(targets)?.getTranslation(Vector3f())
                }
                b.look?.target?.set(position)
                b.hips?.target?.set(position)
                b.chain?.target?.set(position)
            }
            val wanted = if (setup.enabled && def.enabled && found && b.hasTarget) def.weight * (goal?.weight ?: 1f) else 0f
            val atOnce = goal?.atOnce == true
            b.weight = ramp(b.weight, wanted.coerceIn(0f, 1f), dt, if (atOnce) 0f else def.rampSeconds)
            val applied = if (atOnce) b.weight else b.weight * stateWeight(def.name).coerceIn(0f, 1f)
            b.limb?.weight = applied
            b.look?.weight = applied
            b.hips?.weight = applied
            b.chain?.weight = applied
        }
        return setup.problems
    }

    fun detach(rig: IkRig) {
        bound.forEach { b ->
            b.limb?.let(rig.twoBone::remove)
            b.look?.let(rig.lookAt::remove)
            b.hips?.let(rig.boneOffsets::remove)
            b.chain?.let(rig.chains::remove)
        }
        bound.clear()
        builtFor = null
    }

    private fun rebuild(setup: IkSetup, skeleton: Skeleton, rig: IkRig) {
        val previous = bound.associate { it.def.name to it.weight }
        detach(rig)
        val problems = ArrayList<String>()
        for (def in setup.chains.toList()) {
            when (val r = IkChains.resolve(def, skeleton)) {
                is ResolvedChain.Problem -> problems += r.reason
                is ResolvedChain.Bones -> bound += when (def.kind) {
                    IkChainKind.LIMB -> Bound(def, limb = rig.addTwoBone(TwoBoneIkConstraint(r.names[0], r.names[1], r.names[2], space = IkSpace.WORLD)))
                    IkChainKind.LOOK -> {
                        val bone = r.names.last()
                        val index = checkNotNull(skeleton.getBoneByName(bone)) { "no bone named '$bone'" }.index
                        val axis = IkChains.lookAxisOnBone(def, skeleton, index)
                        val look = LookAtConstraint(bone, space = IkSpace.WORLD, axis = axis)
                        look.maxAngleDegrees = def.maxAngleDegrees
                        Bound(def, look = rig.addLookAt(look))
                    }
                    IkChainKind.HIPS -> Bound(def, hips = rig.addBoneOffset(BoneOffsetConstraint(r.names.single(), space = IkSpace.WORLD, target = Vector3f(), maxDistance = def.maxReach)))
                    IkChainKind.CHAIN -> Bound(def, chain = rig.addChain(ChainIkConstraint(r.names, space = IkSpace.WORLD, maxBendDegrees = def.maxBendDegrees)))
                }.also { it.weight = previous[def.name] ?: 0f }
            }
        }
        setup.problems = problems
        builtFor = setup.chains.toList() to skeleton
    }
}

private fun ramp(current: Float, wanted: Float, dt: Float, seconds: Float): Float {
    if (seconds <= 0f) return wanted
    val step = dt / seconds
    return if (wanted > current) minOf(wanted, current + step) else maxOf(wanted, current - step)
}
