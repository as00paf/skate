package com.pafoid.skate.engine.animation.ik

import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.ecs.components.IkChainDef
import com.pafoid.skate.engine.ecs.components.IkChainKind
import com.pafoid.skate.engine.ecs.components.IkSetup
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f

/** A chain's bones on one rig, or why it cannot be set up there. */
sealed interface ResolvedChain {
    data class Bones(val names: List<String>) : ResolvedChain
    data class Problem(val reason: String) : ResolvedChain
}

/** Finds the bones of [IkChainDef]s on a skeleton by humanoid slot, with a bone-name override. Pure. */
object IkChains {
    /** Bones the kind needs: LIMB exactly 3, HIPS exactly 1, CHAIN at least 2 (start and end), LOOK at least 1. */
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
        names.firstOrNull { skeleton.getBoneByName(it) == null }?.let { return ResolvedChain.Problem("'${def.name}': no bone named '$it'") }
        if (def.kind == IkChainKind.CHAIN) return fillChain(def, names, skeleton)
        if (def.kind == IkChainKind.LIMB) {
            val parents = IkPass.parentsOf(skeleton)
            val (root, mid, end) = names.map { skeleton.getBoneByName(it)!!.index }
            if (parents[mid] != root || parents[end] != mid) return ResolvedChain.Problem("'${def.name}': ${names.joinToString(" > ")} is not a parent-child chain")
        }
        return ResolvedChain.Bones(names)
    }

    /** [names] with the bones between each pair added, root first; a problem when one is not under the one before. */
    private fun fillChain(def: IkChainDef, names: List<String>, skeleton: Skeleton): ResolvedChain {
        val parents = IkPass.parentsOf(skeleton)
        val indices = names.map { skeleton.getBoneByName(it)!!.index }
        val out = arrayListOf(indices.first())
        for ((from, to) in indices.zipWithNext()) {
            val between = ArrayList<Int>()
            var b = to
            while (b >= 0 && b != from) { between += b; b = parents[b] }
            if (b != from) return ResolvedChain.Problem("'${def.name}': ${skeleton.bones[to]?.name} is not under ${skeleton.bones[from]?.name}")
            out += between.asReversed()
        }
        return ResolvedChain.Bones(out.map { skeleton.bones[it]!!.name })
    }
}

/**
 * Keeps the constraints of one character's [IkSetup] in its [IkRig]: builds them when the chains or
 * the rig change (leaving constraints added by code alone), then every frame picks each chain's goal or target, and
 * ramps its weight. Pure: the caller resolves target names to world matrices.
 */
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

    /**
     * Updates [rig] from [setup] on [skeleton]. [targets] gives the world matrix of an object by name (null when there
     * is none). [stateWeight] gives the animation's IK weight of a chain by name: state weight times clip curve (ANI-32), ramped over the
     * controller's transitions, so it multiplies after this chain's own ramp. Returns the chains' problems (also
     * stored in [IkSetup.problems]).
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
            // Without a target the chain keeps its last one while it blends out, so the limb does not jump.
            if (found) {
                b.hasTarget = true
                b.limb?.let { c ->
                    c.target.set(position)
                    c.endRotation = if (def.alignRotation) rotation else null
                    c.pole = def.pole.takeIf { it.isNotBlank() }?.let(targets)?.getTranslation(Vector3f())
                }
                b.look?.target?.set(position)
                b.hips?.target?.set(position)
                b.chain?.target?.set(position)
            }
            val wanted = if (setup.enabled && def.enabled && found && b.hasTarget) def.weight * (goal?.weight ?: 1f) else 0f
            b.weight = ramp(b.weight, wanted.coerceIn(0f, 1f), dt, def.rampSeconds)
            val applied = b.weight * stateWeight(def.name).coerceIn(0f, 1f)
            b.limb?.weight = applied
            b.look?.weight = applied
            b.hips?.weight = applied
            b.chain?.weight = applied
        }
        return setup.problems
    }

    /** Removes this binder's constraints from [rig] (the setup was removed). */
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
        // Carry the ramped weights over by chain name, so editing one chain does not pop the others.
        val previous = bound.associate { it.def.name to it.weight }
        detach(rig)
        val problems = ArrayList<String>()
        for (def in setup.chains.toList()) {
            when (val r = IkChains.resolve(def, skeleton)) {
                is ResolvedChain.Problem -> problems += r.reason
                is ResolvedChain.Bones -> bound += when (def.kind) {
                    IkChainKind.LIMB -> Bound(def, limb = rig.addTwoBone(TwoBoneIkConstraint(r.names[0], r.names[1], r.names[2], space = IkSpace.WORLD)))
                    IkChainKind.LOOK -> Bound(def, look = rig.addLookAt(LookAtConstraint(r.names.last(), space = IkSpace.WORLD, axis = Vector3f(def.axis), maxAngleDegrees = def.maxAngleDegrees)))
                    IkChainKind.HIPS -> Bound(def, hips = rig.addBoneOffset(BoneOffsetConstraint(r.names.single(), space = IkSpace.WORLD, target = Vector3f(), maxDistance = def.maxReach)))
                    IkChainKind.CHAIN -> Bound(def, chain = rig.addChain(ChainIkConstraint(r.names, space = IkSpace.WORLD, maxBendDegrees = def.maxBendDegrees)))
                }.also { it.weight = previous[def.name] ?: 0f }
            }
        }
        setup.problems = problems
        builtFor = setup.chains.toList() to skeleton
    }
}

/** Moves [current] toward [wanted] at a rate that crosses 0..1 in [seconds]. */
private fun ramp(current: Float, wanted: Float, dt: Float, seconds: Float): Float {
    if (seconds <= 0f) return wanted
    val step = dt / seconds
    return if (wanted > current) minOf(wanted, current + step) else maxOf(wanted, current - step)
}
