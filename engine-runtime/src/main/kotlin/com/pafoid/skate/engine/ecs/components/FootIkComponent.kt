package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.gameplay.ik.FootIkLeg
import com.pafoid.skate.engine.gameplay.ik.LegIk
import com.pafoid.skate.engine.gameplay.ik.PushStride
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * Shifts each animated foot by the ground's height difference from the character's floor (the model origin) and
 * lowers the pelvis for the lower foot. On flat ground the pose is unchanged. Fades out above [activeBelowSpeed].
 */
@Serializable
@Suppress("LongParameterList") // Every field is a serialized inspector property.
class FootIkComponent(
    @Range(min = 0.0, max = 1.0) var weight: Float = 1f,
    @Range(min = 0.0) var rampSeconds: Float = 0.15f,
    /** m/s; the skater walks at 2.5 m/s. */
    @Range(min = 0.0) var activeBelowSpeed: Float = 3f,
    /** m/s above [activeBelowSpeed]; while it fades the targets hold still. */
    @Range(min = 0.0) var speedFade: Float = 1f,
    var onlyGrounded: Boolean = true,
    /** While mounted the deck lock places the feet. */
    var notWhileMounted: Boolean = true,
    /** [HumanoidBone] slot names or raw bone names. */
    var legs: MutableList<LegIk> = LegIk.humanoid(),
    /** Meters. */
    @Range(min = 0.0) var probeUp: Float = 0.4f,
    /** Meters. */
    @Range(min = 0.0) var probeDown: Float = 0.6f,
    /** Meters. */
    @Range(min = 0.0) var maxReach: Float = 0.4f,
    var pelvisBone: String = HumanoidBone.HIPS.name,
    @Range(min = 0.0, max = 1.0) var hipDrop: Float = 1f,
    /** Meters, so walking down stairs does not bob the body by a whole riser. */
    @Range(min = 0.0) var maxHipDrop: Float = 0.1f,
    /** Seconds; 0 turns it off. */
    @Range(min = 0.0) var swingLookahead: Float = 0.15f,
    /** Meters. */
    @Range(min = 0.0) var maxLookahead: Float = 0.35f,
    /**
     * m/s. A planted foot of a moving character moves slower than the body, even when the clip's stride is off, so the
     * body speed also counts.
     */
    @Range(min = 0.0) var swingSpeed: Float = 0.4f,
    /** Seconds; 0 follows at once. */
    @Range(min = 0.0) var smoothing: Float = 0.08f,
    @Range(min = 0.0, max = 1.0) var footRoll: Float = 1f,
    /** Degrees. */
    @Range(min = 0.0, max = 90.0) var maxRollDegrees: Float = 35f,
    var deckLock: Boolean = true,
    @Range(min = 0.0, max = 1.0) var deckLockWeight: Float = 1f,
    var leftFootForward: Boolean = true,
    /** Meters toward the nose. A board `front foot` socket wins. */
    @Range(min = 0.0) var deckFrontFoot: Float = 0.2f,
    /** Meters toward the tail. A board `back foot` socket wins. */
    @Range(min = 0.0) var deckBackFoot: Float = 0.2f,
    /** Meters above the mount's origin; not used for a foot standing on a socket. */
    var deckHeight: Float = 0.05f,
    var deckFollowSpin: Boolean = false,
    var pushStep: Boolean = true,
    /** Gameplay can drive the cycle with `pushPhase` instead. */
    var pushState: String = "push",
    /**
     * The bundled push clip steps off with the front foot while the back foot slides up to the front spot; a clip that
     * pushes with the back foot turns it off.
     */
    var pushWithFrontFoot: Boolean = true,
    /** The [pushState] clip's time (0..1) when its foot leaves the deck; the times below count from there. */
    @Range(min = 0.0, max = 1.0) var pushStart: Float = 0.17f,
    /** Cycle time (0..1). */
    @Range(min = 0.0, max = 1.0) var pushLiftEnd: Float = 0.21f,
    /** Cycle time (0..1). */
    @Range(min = 0.0, max = 1.0) var pushPlantEnd: Float = 0.37f,
    /** Cycle time (0..1); the foot rests on the deck for the rest of the cycle. */
    @Range(min = 0.0, max = 1.0) var pushReturnEnd: Float = 0.46f,
    /** Meters toward the nose. */
    var pushPlantAlong: Float = 0.05f,
    /** Meters, on the rider's toe side. */
    @Range(min = 0.0) var pushPlantSide: Float = 0.25f,
    /** Meters. */
    @Range(min = 0.0) var pushStepHeight: Float = 0.06f,
    /** Meters the planted foot stays behind its spot before it slides along. */
    @Range(min = 0.0) var pushMaxStride: Float = 0.5f,
    var debugDraw: Boolean = false,
) : Component() {

    /** Set by gameplay, 0..1. */
    @Transient
    var frontFootDeckWeight: Float = 1f

    /** Set by gameplay, 0..1. A push does not need it: see [pushPhase]. */
    @Transient
    var backFootDeckWeight: Float = 1f

    /** Meters above the deck, set by gameplay: the feet clear a board turning through a trick. */
    @Transient
    var deckLift: Float = 0f

    /** Meters toward the rider's toe side (negative: heel side), set by gameplay: the front foot flicking a flip. */
    @Transient
    var frontFootFlick: Float = 0f

    /** Meters the hips sink on the board, set by gameplay: the rider crouches before a pop. The feet stay on the deck. */
    @Transient
    var deckCrouch: Float = 0f

    /** [deckCrouch], smoothed. */
    @Transient
    var crouch: Float = 0f

    /** Negative (the default) takes the cycle time from the animator while it plays [pushState]. */
    @Transient
    var pushPhase: Float = -1f

    /** -1 when not pushing. */
    @Transient
    var pushCycle: Float = -1f

    @Transient
    var pushStepPhase: PushStride.Phase = PushStride.Phase.DECK

    val pushTiming: PushStride.Timing
        get() {
            val lift = pushLiftEnd.coerceIn(0f, 1f)
            val plant = pushPlantEnd.coerceIn(lift, 1f)
            return PushStride.Timing(lift, plant, pushReturnEnd.coerceIn(plant, 1f))
        }

    /** Empty until bound to a skeleton. */
    @Transient
    val legStates: MutableList<FootIkLeg> = ArrayList()

    /** 0 when off, airborne or mounted. */
    @Transient
    var appliedWeight: Float = 0f

    /** Meters, negative = down. */
    @Transient
    var pelvisOffset: Float = 0f

    @Transient
    var resolvedPelvis: String? = null

    @Transient
    var speed: Float = 0f

    @Transient
    var frozen: Boolean = false

    /** Meters, set by the game each frame (sand, snow, mud). The collider is not changed. */
    @Transient
    var sinkDepth: Float = 0f

    @Transient
    var sink: Float = 0f

    /** Swimming: the legs fade out. */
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
        deckLift = 0f
        frontFootFlick = 0f
        deckCrouch = 0f
        crouch = 0f
        pushPhase = -1f
        pushCycle = -1f
        pushStepPhase = PushStride.Phase.DECK
    }
}

/** Shown read-only by the inspector. */
val FOOT_IK_RUNTIME_FIELDS = setOf(
    "legStates", "appliedWeight", "pelvisOffset", "resolvedPelvis", "speed", "frozen", "frontFootDeckWeight",
    "backFootDeckWeight", "deckLift", "frontFootFlick", "deckCrouch", "crouch", "pushPhase", "pushCycle", "pushStepPhase", "pushTiming",
)
