package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.gameplay.ik.FootIkLeg
import com.pafoid.skate.engine.gameplay.ik.LegIk
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * Plants a character's feet on uneven ground (GPL-40 §4, GPL-40g = ANI-34). `FootIkSystem` probes the ground under
 * each animated foot after the animation and shifts the foot up or down by the ground's height difference from the
 * character's floor (the model origin), lowering the pelvis for the lower foot. The stride is kept: on flat ground
 * the pose is unchanged. IK applies while standing or moving slowly and fades out above [activeBelowSpeed].
 * Turn it off with the component's enabled toggle; the weights ramp out over [rampSeconds].
 */
@Serializable
class FootIkComponent(
    /** Overall IK weight, 0..1. */
    @Range(min = 0.0, max = 1.0) var weight: Float = 1f,
    /** Seconds to blend the IK weight in or out. */
    @Range(min = 0.0) var rampSeconds: Float = 0.15f,
    /** Full IK up to this horizontal speed (m/s). */
    @Range(min = 0.0) var activeBelowSpeed: Float = 0.5f,
    /** IK fades out over this many m/s above [activeBelowSpeed]; while it fades the targets hold still. */
    @Range(min = 0.0) var speedFade: Float = 0.5f,
    /** Only while the character stands on ground. */
    var onlyGrounded: Boolean = true,
    /** Not while the character rides a mount (the deck lock places the feet). */
    var notWhileMounted: Boolean = true,
    /** Leg bones ([HumanoidBone] slot names or raw bone names). */
    var legs: MutableList<LegIk> = LegIk.humanoid(),
    /** How far above the floor the probe under each foot starts (m). */
    @Range(min = 0.0) var probeUp: Float = 0.4f,
    /** How far below the floor it ends (m). */
    @Range(min = 0.0) var probeDown: Float = 0.6f,
    /** Largest ground height difference from the floor a foot follows (m). */
    @Range(min = 0.0) var maxReach: Float = 0.4f,
    /** Bone lowered for the lower foot ([HumanoidBone] slot name or raw bone name). */
    var pelvisBone: String = HumanoidBone.HIPS.name,
    /** How much of the lower foot's offset the pelvis follows, 0..1. */
    @Range(min = 0.0, max = 1.0) var hipDrop: Float = 1f,
    /** Seconds over which foot offsets and the pelvis follow the ground (0: at once). */
    @Range(min = 0.0) var smoothing: Float = 0.08f,
    /** How much each foot rolls to the ground's slope, 0 (flat) to 1 (on the surface). */
    @Range(min = 0.0, max = 1.0) var footRoll: Float = 1f,
    /** Largest roll away from the animated foot orientation (degrees). */
    @Range(min = 0.0, max = 90.0) var maxRollDegrees: Float = 35f,
    /** While mounted, the feet stand on the deck of the mount (the board), through ollies, pushes and landings. */
    var deckLock: Boolean = true,
    /** Overall weight of the deck lock, 0..1. */
    @Range(min = 0.0, max = 1.0) var deckLockWeight: Float = 1f,
    /** The left foot is the front one (a "regular" stance). Off: the right foot leads. */
    var leftFootForward: Boolean = true,
    /** Distance of the front foot from the deck's centre, toward the nose (m). */
    @Range(min = 0.0) var deckFrontFoot: Float = 0.2f,
    /** Distance of the back foot from the deck's centre, toward the tail (m). */
    @Range(min = 0.0) var deckBackFoot: Float = 0.2f,
    /** Height of the deck's top above the mount object's origin (m). */
    var deckHeight: Float = 0.05f,
    /** The feet follow the board's trick spin (a shuvit turns them with it). Off: the board turns under the feet. */
    var deckFollowSpin: Boolean = false,
    /** Draws the probes, ground hits, targets and the solved legs in the game view. */
    var debugDraw: Boolean = false,
) : Component() {

    /** Gameplay's weight (0..1) for the front foot's deck lock; the skater lowers the back foot's while pushing. */
    @Transient
    var frontFootDeckWeight: Float = 1f

    @Transient
    var backFootDeckWeight: Float = 1f

    /** One entry per bound leg, in [legs] order (empty until bound to a skeleton). */
    @Transient
    val legStates: MutableList<FootIkLeg> = ArrayList()

    /** Weight the legs ramp toward this frame: [weight] x speed factor, 0 when off, airborne or mounted. */
    @Transient
    var appliedWeight: Float = 0f

    /** Current pelvis offset (m, negative = down). */
    @Transient
    var pelvisOffset: Float = 0f

    /** The rig bone [pelvisBone] resolved to; null when the rig has none. */
    @Transient
    var resolvedPelvis: String? = null

    /** Horizontal speed the weight was computed from (m/s). */
    @Transient
    var speed: Float = 0f

    /** True while the targets hold still (speed above [activeBelowSpeed]). */
    @Transient
    var frozen: Boolean = false

    override fun reset() {
        legStates.forEach { it.weight = 0f; it.offset = 0f; it.targetOffset = 0f; it.valid = false; it.normal.set(0f, 1f, 0f); it.deckWeight = 0f }
        appliedWeight = 0f
        pelvisOffset = 0f
        speed = 0f
        frozen = false
        frontFootDeckWeight = 1f
        backFootDeckWeight = 1f
    }

    companion object {
        /** Runtime fields, shown read-only by the inspector instead of as editable rows. */
        val RUNTIME_FIELDS = setOf("legStates", "appliedWeight", "pelvisOffset", "resolvedPelvis", "speed", "frozen", "frontFootDeckWeight", "backFootDeckWeight")
    }
}
