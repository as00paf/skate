package com.pafoid.skate.engine.animation.graph

import kotlinx.serialization.Serializable
import org.joml.Quaternionf

/** How a [LayerDef]'s pose goes onto the layers under it. */
enum class LayerBlend {
    /** The layer's pose replaces the one under it on the masked bones (aiming arms over a walk). */
    OVERRIDE,

    /** The layer's clips add their movement from their own first frame (a flinch on top of whatever plays). */
    ADDITIVE,
}

/**
 * A layer of an [AnimationControllerAsset] (ANI-57): its own small state machine over the same parameters, played on
 * top of the base states, limited to [mask]. A state with no motion (`""`) is the layer's "off" state: the layer fades
 * out over the transition into it and in over the transition out of it, so a layer usually defaults to such a state
 * and goes to its clips on a parameter (`aiming TRUE`, `hit TRIGGER`).
 */
@Serializable
data class LayerDef(
    val name: String,
    val defaultState: String,
    val states: List<StateDef>,
    val transitions: List<TransitionDef> = emptyList(),
    val mask: AnimatorMaskDef = AnimatorMaskDef(),
    val blend: LayerBlend = LayerBlend.OVERRIDE,
    /** The layer's weight while one of its clips plays, 0..1. */
    val weight: Float = 1f,
) {
    init {
        require(name.isNotBlank()) { "A layer needs a name" }
        val names = states.map { it.name }.toSet()
        require(names.size == states.size) { "Layer '$name': duplicate state names" }
        require(defaultState in names) { "Layer '$name': unknown default state '$defaultState'" }
        transitions.forEach {
            require(it.to in names && (it.from == null || it.from in names) && it.exceptFrom.all { e -> e in names }) {
                "Layer '$name': transition references unknown state: $it"
            }
        }
    }

    /** The layer's states without a clip: while they play the layer is off. */
    val offStates: Set<String> get() = states.filter { it.motion.isEmpty() }.mapTo(HashSet()) { it.name }

    /** The layer as a controller of its own, for its state machine. */
    internal fun asController(): AnimationControllerAsset =
        AnimationControllerAsset(name = name, defaultState = defaultState, states = states, transitions = transitions)
}

/**
 * Writes `base + delta * w` into [out], per bone scaled by [mask] (all bones when null): [delta] is an additive pose
 * (rotation from the identity, translation from zero, scale from one), as [additiveDelta] makes. [out] may alias [base].
 */
fun addPoseMasked(base: Pose, delta: Pose, w: Float, mask: BoneMask?, out: Pose) {
    require(base.boneCount == delta.boneCount && base.boneCount == out.boneCount) { "Pose bone count mismatch" }
    val qb = Quaternionf()
    val qd = Quaternionf()
    val identity = Quaternionf()
    for (i in 0 until base.boneCount) {
        val k = (w * (mask?.weight(i) ?: 1f)).coerceIn(0f, 1f)
        for (c in 0 until 3) {
            val o = i * 3 + c
            out.translations[o] = base.translations[o] + delta.translations[o] * k
            out.scales[o] = base.scales[o] * (1f + (delta.scales[o] - 1f) * k)
        }
        val o = i * 4
        qb.set(base.rotations[o], base.rotations[o + 1], base.rotations[o + 2], base.rotations[o + 3])
        qd.set(delta.rotations[o], delta.rotations[o + 1], delta.rotations[o + 2], delta.rotations[o + 3])
        identity.identity().slerp(qd, k)
        qb.mul(identity).normalize()
        out.rotations[o] = qb.x; out.rotations[o + 1] = qb.y; out.rotations[o + 2] = qb.z; out.rotations[o + 3] = qb.w
    }
}

/** Writes the movement from [reference] to [pose] into [out] (per bone: `inverse(ref) * rot`, `t - ref`, `s / ref`). [out] may alias [pose]. */
fun additiveDelta(reference: Pose, pose: Pose, out: Pose) {
    require(reference.boneCount == pose.boneCount && pose.boneCount == out.boneCount) { "Pose bone count mismatch" }
    val qr = Quaternionf()
    val qp = Quaternionf()
    for (i in 0 until pose.boneCount) {
        for (c in 0 until 3) {
            val o = i * 3 + c
            out.translations[o] = pose.translations[o] - reference.translations[o]
            val r = reference.scales[o]
            out.scales[o] = if (r != 0f) pose.scales[o] / r else 1f
        }
        val o = i * 4
        qr.set(reference.rotations[o], reference.rotations[o + 1], reference.rotations[o + 2], reference.rotations[o + 3])
        qp.set(pose.rotations[o], pose.rotations[o + 1], pose.rotations[o + 2], pose.rotations[o + 3])
        qr.conjugate().mul(qp).normalize()
        out.rotations[o] = qr.x; out.rotations[o + 1] = qr.y; out.rotations[o + 2] = qr.z; out.rotations[o + 3] = qr.w
    }
}
