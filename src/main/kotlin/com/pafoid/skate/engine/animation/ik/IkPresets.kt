package com.pafoid.skate.engine.animation.ik

import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.ecs.components.IkChainDef
import com.pafoid.skate.engine.ecs.components.IkChainKind

/** One-click chain sets for the IK inspector (ANI-28 §5). Bones by humanoid slot, so they fit any humanoid rig. */
enum class IkPreset {
    /** Feet on target objects (aligned to them) and a head look-at: a character standing or walking on uneven ground. */
    HUMANOID_WALKER,

    /** Feet on the board's `front foot` / `back foot` targets, hands on the `grab` / `rail` goals, a look at `landing`. */
    SKATER,

    /**
     * Traversal (ANI-46, for vaults and ledges): feet and hands on the `left foot` / `right foot` / `left hand` /
     * `right hand` goals (wall feet, ledge or vault hands), the hips on `hips` (against the wall), the spine leaning to
     * `lean`, a look at `look`. All goals: nothing moves until gameplay sets them.
     */
    PARKOUR;

    val chains: List<IkChainDef> get() = when (this) {
        HUMANOID_WALKER -> listOf(
            leg("Left foot", LEFT_LEG, target = "Left foot target"),
            leg("Right foot", RIGHT_LEG, target = "Right foot target"),
            look(target = "Look target"),
        )
        SKATER -> listOf(
            leg("Left foot", LEFT_LEG, target = "front foot"),
            leg("Right foot", RIGHT_LEG, target = "back foot"),
            IkChainDef("Left hand", IkChainKind.LIMB, LEFT_ARM, goal = "grab", alignRotation = true),
            IkChainDef("Right hand", IkChainKind.LIMB, RIGHT_ARM, goal = "rail", alignRotation = true),
            look(goal = "landing"),
        )
        PARKOUR -> listOf(
            IkChainDef("Left foot", IkChainKind.LIMB, LEFT_LEG, goal = "left foot", alignRotation = true),
            IkChainDef("Right foot", IkChainKind.LIMB, RIGHT_LEG, goal = "right foot", alignRotation = true),
            IkChainDef("Left hand", IkChainKind.LIMB, LEFT_ARM, goal = "left hand", alignRotation = true),
            IkChainDef("Right hand", IkChainKind.LIMB, RIGHT_ARM, goal = "right hand", alignRotation = true),
            IkChainDef("Hips", IkChainKind.HIPS, listOf(HumanoidBone.HIPS), goal = "hips"),
            IkChainDef("Spine", IkChainKind.CHAIN, listOf(HumanoidBone.SPINE, HumanoidBone.NECK), goal = "lean"),
            look(goal = "look"),
        )
    }
}

/** The preset whose chains are exactly [chains], or null (custom chains). */
fun matchingIkPreset(chains: List<IkChainDef>): IkPreset? = IkPreset.entries.firstOrNull { it.chains == chains }

private val LEFT_LEG = listOf(HumanoidBone.LEFT_UPPER_LEG, HumanoidBone.LEFT_LOWER_LEG, HumanoidBone.LEFT_FOOT)
private val RIGHT_LEG = listOf(HumanoidBone.RIGHT_UPPER_LEG, HumanoidBone.RIGHT_LOWER_LEG, HumanoidBone.RIGHT_FOOT)
private val LEFT_ARM = listOf(HumanoidBone.LEFT_UPPER_ARM, HumanoidBone.LEFT_LOWER_ARM, HumanoidBone.LEFT_HAND)
private val RIGHT_ARM = listOf(HumanoidBone.RIGHT_UPPER_ARM, HumanoidBone.RIGHT_LOWER_ARM, HumanoidBone.RIGHT_HAND)

private fun leg(name: String, slots: List<HumanoidBone>, target: String) =
    IkChainDef(name, IkChainKind.LIMB, slots, target = target, alignRotation = true)

private fun look(target: String = "", goal: String = "") =
    IkChainDef("Look", IkChainKind.LOOK, listOf(HumanoidBone.HEAD), target = target, goal = goal)
