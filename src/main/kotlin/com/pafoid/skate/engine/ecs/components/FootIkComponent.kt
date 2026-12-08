package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.gameplay.ik.FootIkLeg
import com.pafoid.skate.engine.gameplay.ik.LegIk
import com.pafoid.skate.engine.gameplay.ik.PushStride
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * Plants a character's feet on uneven ground (GPL-40 §4, GPL-40g = ANI-34). `FootIkSystem` probes the ground under
 * each animated foot after the animation and shifts the foot up or down by the ground's height difference from the
 * character's floor (the model origin), lowering the pelvis for the lower foot. The stride is kept: on flat ground
 * the pose is unchanged. IK applies while standing and walking (stairs: the swing lookahead and the pelvis cap, ANI-50)
 * and fades out above [activeBelowSpeed], toward running speed.
 * Turn it off with the component's enabled toggle; the weights ramp out over [rampSeconds].
 */
@Serializable
class FootIkComponent(
    /** Overall IK weight, 0..1. */
    @Range(min = 0.0, max = 1.0) var weight: Float = 1f,
    /** Seconds to blend the IK weight in or out. */
    @Range(min = 0.0) var rampSeconds: Float = 0.15f,
    /** Full IK up to this horizontal speed (m/s): walking included (ANI-50; the skater walks at 2.5 m/s). */
    @Range(min = 0.0) var activeBelowSpeed: Float = 3f,
    /** IK fades out over this many m/s above [activeBelowSpeed]; while it fades the targets hold still. */
    @Range(min = 0.0) var speedFade: Float = 1f,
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
    /** Farthest the pelvis drops (m), so walking down stairs does not bob the body by a whole riser (GPL-54). */
    @Range(min = 0.0) var maxHipDrop: Float = 0.1f,
    /** A swinging foot is placed where it will be this many seconds ahead (stairs: the next tread); 0 turns it off. */
    @Range(min = 0.0) var swingLookahead: Float = 0.15f,
    /** Farthest ahead a swinging foot looks (m). */
    @Range(min = 0.0) var maxLookahead: Float = 0.35f,
    /**
     * A foot moving faster than this (m/s, horizontal) and faster than the body is swinging; else it is planted (a
     * planted foot of a moving character moves slower than the body, even when the clip's stride is off, ANI-50).
     */
    @Range(min = 0.0) var swingSpeed: Float = 0.4f,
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
    /** Distance of the front foot from the deck's centre, toward the nose (m). A board `front foot` socket wins (ANI-44). */
    @Range(min = 0.0) var deckFrontFoot: Float = 0.2f,
    /** Distance of the back foot from the deck's centre, toward the tail (m). A board `back foot` socket wins. */
    @Range(min = 0.0) var deckBackFoot: Float = 0.2f,
    /** Height of the deck's top above the mount object's origin (m); not used for a foot standing on a socket. */
    var deckHeight: Float = 0.05f,
    /** The feet follow the board's trick spin (a shuvit turns them with it). Off: the board turns under the feet. */
    var deckFollowSpin: Boolean = false,
    /** While pushing, the back foot steps off the deck onto the ground beside the board and back (ANI-42). */
    var pushStep: Boolean = true,
    /** Animator state (or clip) whose normalized time is the push cycle; gameplay can drive it with `pushPhase`. */
    var pushState: String = "push",
    /** Push cycle time (0..1) by which the push foot has left the deck and reached the ground. */
    @Range(min = 0.0, max = 1.0) var pushLiftEnd: Float = 0.2f,
    /** Push cycle time until which the push foot stays planted on the ground. */
    @Range(min = 0.0, max = 1.0) var pushPlantEnd: Float = 0.55f,
    /** Push cycle time by which the push foot is back on the deck; it rests there for the rest of the cycle. */
    @Range(min = 0.0, max = 1.0) var pushReturnEnd: Float = 0.8f,
    /** Where the push foot plants along the board, from the deck's centre toward the nose (m). */
    var pushPlantAlong: Float = 0.05f,
    /** How far beside the board's centreline the push foot plants, on the rider's toe side (m). */
    @Range(min = 0.0) var pushPlantSide: Float = 0.25f,
    /** How high the push foot rises while it steps between the deck and the ground (m). */
    @Range(min = 0.0) var pushStepHeight: Float = 0.06f,
    /** Farthest the planted foot stays behind its spot beside the board before it slides along (m). */
    @Range(min = 0.0) var pushMaxStride: Float = 0.5f,
    /** Draws the probes, ground hits, targets and the solved legs in the game view. */
    var debugDraw: Boolean = false,
) : Component() {

    /** Gameplay's weight (0..1) for the front foot's deck lock (1: on the deck). */
    @Transient
    var frontFootDeckWeight: Float = 1f

    /** Gameplay's weight (0..1) for the back foot's deck lock. A push does not need it: see [pushPhase]. */
    @Transient
    var backFootDeckWeight: Float = 1f

    /**
     * Push cycle time (0..1) set by gameplay to drive the push foot itself; negative (the default) takes it from the
     * animator while it plays [pushState].
     */
    @Transient
    var pushPhase: Float = -1f

    /** Push cycle time used this frame, -1 when not pushing. */
    @Transient
    var pushCycle: Float = -1f

    /** Phase of the push foot this frame. */
    @Transient
    var pushStepPhase: PushStride.Phase = PushStride.Phase.DECK

    /** Timing of the push cycle from the tuning fields, kept in order. */
    val pushTiming: PushStride.Timing
        get() {
            val lift = pushLiftEnd.coerceIn(0f, 1f)
            val plant = pushPlantEnd.coerceIn(lift, 1f)
            return PushStride.Timing(lift, plant, pushReturnEnd.coerceIn(plant, 1f))
        }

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

    /**
     * How deep the feet sink into a soft ground under them now (m: sand, snow, mud; ANI-50), set by the game each
     * frame (the surface's sink depth). The feet and the pelvis go down by it; the collider is not changed.
     */
    @Transient
    var sinkDepth: Float = 0f

    /** The sink applied now (m), eased toward [sinkDepth]. */
    @Transient
    var sink: Float = 0f

    /** Set by gameplay while the feet have nothing to stand on (swimming, GPL-29): the legs fade out. */
    @Transient
    var suspended: Boolean = false

    override fun reset() {
        suspended = false
        legStates.forEach { it.weight = 0f; it.offset = 0f; it.targetOffset = 0f; it.valid = false; it.normal.set(0f, 1f, 0f); it.deckWeight = 0f; it.pushHeld = false; it.hasPrevFoot = false; it.swinging = false }
        appliedWeight = 0f
        pelvisOffset = 0f
        speed = 0f
        frozen = false
        sinkDepth = 0f
        sink = 0f
        frontFootDeckWeight = 1f
        backFootDeckWeight = 1f
        pushPhase = -1f
        pushCycle = -1f
        pushStepPhase = PushStride.Phase.DECK
    }
}

/** Runtime fields, shown read-only by the inspector instead of as editable rows. */
val FOOT_IK_RUNTIME_FIELDS = setOf("legStates", "appliedWeight", "pelvisOffset", "resolvedPelvis", "speed", "frozen", "frontFootDeckWeight", "backFootDeckWeight", "pushPhase", "pushCycle", "pushStepPhase", "pushTiming")
