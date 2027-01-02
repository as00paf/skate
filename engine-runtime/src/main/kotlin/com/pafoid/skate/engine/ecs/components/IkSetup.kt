package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.animation.hold.HandShape
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Quaternionf
import org.joml.Vector3f

@Serializable
enum class IkChainKind {
    LIMB,
    LOOK,
    /** At most [IkChainDef.maxReach] metres. Solved before the other chains, so the limbs reach from where it lands. */
    HIPS,

    /** The bones between start and end are filled in from the rig. Solved before LIMB chains: limbs reach from it. */
    CHAIN,
}

/**
 * Bones come from humanoid [slots], or [boneNames] for other rigs. The gameplay [goal] wins when set, else the nearest
 * object named [target]: under the character, then under its parent, and so on up to the whole scene.
 */
@Serializable
data class IkChainDef(
    val name: String,
    val kind: IkChainKind = IkChainKind.LIMB,
    /** LIMB: upper, lower, end. LOOK: the bone that turns. HIPS: the bone that moves. CHAIN: start and end. */
    val slots: List<HumanoidBone> = emptyList(),
    /** Same order as [slots]; empty uses [slots]. */
    val boneNames: List<String> = emptyList(),
    val target: String = "",
    /** LIMB; empty bends naturally. */
    val pole: String = "",
    /** Wins over [target] while set. */
    val goal: String = "",
    @Range(min = 0.0, max = 1.0, step = 0.01) val weight: Float = 1f,
    /** Seconds. */
    @Range(min = 0.0, max = 5.0, step = 0.01) val rampSeconds: Float = 0.15f,
    /** LIMB only. */
    val alignRotation: Boolean = false,
    /** LOOK, degrees. */
    @Range(min = 0.0, max = 180.0, step = 1.0) val maxAngleDegrees: Float = 70f,
    /**
     * LOOK only: where the face points in the bind pose, in the character's space (+Z forward), so one axis fits every
     * rig whatever the roll of its head bone.
     */
    @Contextual val axis: Vector3f = Vector3f(0f, 0f, 1f),
    /** HIPS, metres. */
    @Range(min = 0.0, max = 2.0, step = 0.01) val maxReach: Float = 0.5f,
    /** CHAIN, degrees per joint. */
    @Range(min = 0.0, max = 180.0, step = 1.0) val maxBendDegrees: Float = 40f,
    val enabled: Boolean = true,
)

class IkGoal(val position: Vector3f = Vector3f(), var rotation: Quaternionf? = null, var weight: Float = 1f) {
    /** LIMB: the elbow or knee bends toward this point; null: as the chain's own pole says. */
    var pole: Vector3f? = null

    /**
     * Its chain takes the goal at once and in full, as the limb is there already; false: over the chain's own ramp, and
     * as far as the clip and the state let it.
     */
    var atOnce = false

    /** An arm: how the hand closes; null: as in the clip. */
    var handShape: HandShape? = null
}

/** Gameplay sets named goals (board sockets, rail grabs, the landing point) without knowing the chains. */
@Serializable
data class IkSetup(
    val chains: MutableList<IkChainDef> = mutableListOf(),
) : Component() {
    /** Not saved. */
    @Transient
    val goals = HashMap<String, IkGoal>()

    /** Missing bones; not saved. */
    @Transient
    var problems: List<String> = emptyList()

    /** Edit mode: dragging a target bends the character without Play. Not saved. */
    @Transient
    var preview: Boolean = false

    /** The goal, without a [IkGoal.pole] or a [IkGoal.handShape] and not [IkGoal.atOnce]: set those on it. */
    fun setGoal(name: String, position: Vector3f, rotation: Quaternionf? = null, weight: Float = 1f): IkGoal {
        val goal = goals.getOrPut(name) { IkGoal() }
        goal.position.set(position)
        goal.rotation = rotation?.let { Quaternionf(it) }
        goal.weight = weight
        goal.pole = null
        goal.handShape = null
        goal.atOnce = false
        return goal
    }

    /** Its chains go back to their target object, or blend out. */
    fun clearGoal(name: String) { goals.remove(name) }
}
