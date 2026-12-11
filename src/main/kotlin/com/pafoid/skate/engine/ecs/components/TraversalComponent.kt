package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.traversal.ClimbHold
import com.pafoid.skate.engine.gameplay.traversal.ClimbRefusal
import com.pafoid.skate.engine.gameplay.traversal.ClimbTuning
import com.pafoid.skate.engine.gameplay.traversal.ClipMove
import com.pafoid.skate.engine.gameplay.traversal.LedgeHold
import com.pafoid.skate.engine.gameplay.traversal.LedgeRefusal
import com.pafoid.skate.engine.gameplay.traversal.LedgeTuning
import com.pafoid.skate.engine.gameplay.traversal.MoveClip
import com.pafoid.skate.engine.gameplay.traversal.MoveClipSource
import com.pafoid.skate.engine.gameplay.traversal.MovePath
import com.pafoid.skate.engine.gameplay.traversal.TraversalBands
import com.pafoid.skate.engine.gameplay.traversal.TraversalResult
import com.pafoid.skate.engine.gameplay.traversal.TraversalSensor
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.gameplay.traversal.VaultPlan
import com.pafoid.skate.engine.gameplay.traversal.VaultRefusal
import com.pafoid.skate.engine.gameplay.traversal.VaultTuning
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector3f

/**
 * Parkour moves for a player character (GPL-55, ANI-33 §4.4): which moves are allowed, how they trigger, the sensor's
 * height and distance bands and the vault's tuning. `TraversalSystem` reads it each frame; while a move plays the body
 * is kinematic and follows the move, and on-foot locomotion waits.
 *
 * - **Vault:** jump near a box between the step and vault heights; with [autoVault], running into one at
 *   [autoVaultSpeed] or faster vaults on its own (human decision Q5).
 * - **Ledge (GPL-56):** jump near a ledge between the vault and ledge heights to grab it and hang; then shimmy
 *   sideways along it, climb up (jump or push toward the wall) or drop (crouch or pull away). With [airGrab]
 *   (GPL-80) a ledge that comes within that band ahead while airborne is caught on its own.
 * - **Step-up, wall run, climbing (GPL-61):** walking into a knee-high step steps up onto it; a jump at a ledge while
 *   running runs up the wall onto its top; a jump at a wall or ladder with a `ClimbableComponent` climbs it (a ladder
 *   also by walking into it): the stick toward it climbs up, away climbs down, crouch lets go, and at the top it climbs
 *   onto it.
 *
 * Each move follows its clip's root movement when the Animator has the clip ([animations]), bent onto the obstacle by
 * the clip's warp windows; without the clip it follows a built-in path with the clip's measurements.
 */
@Serializable
class TraversalComponent(
    /** Vault over waist-high obstacles. */
    var vault: Boolean = true,
    /** Running into a vaultable box vaults without the jump button. */
    var autoVault: Boolean = true,
    /** Horizontal speed (m/s) from which running into a box vaults on its own; at a walk, jump to vault. */
    @Range(min = 0.0) var autoVaultSpeed: Float = 5f,
    /** What the sensor sees ahead: reach, step / vault / ledge heights, contact distances and tolerances. */
    var bands: TraversalBands = TraversalBands(),
    /** How the vault moves the body. */
    var vaultTuning: VaultTuning = VaultTuning(),
    /** Grab ledges, hang, shimmy, climb up and drop. */
    var ledge: Boolean = true,
    /** How ledge moves move the body. */
    var ledgeTuning: LedgeTuning = LedgeTuning(),
    /** In the air (a jump, a fall), a ledge at hand height ahead is caught without a press. */
    var airGrab: Boolean = true,
    /** Seconds after a move ends (a drop, a let-go) before a ledge can be caught in the air again. */
    @Range(min = 0.0, max = 5.0) var regrabDelay: Float = 0.5f,
    /** Step up onto knee-high steps while walking into them. */
    var stepUp: Boolean = true,
    /** Run up walls onto their top with a jump at a ledge while running. */
    var wallRun: Boolean = true,
    /** Climb walls and ladders marked climbable. */
    var climb: Boolean = true,
    /** How step-ups, wall runs and climbing move the body. */
    var climbTuning: ClimbTuning = ClimbTuning(),
    /** A swimmer climbs out of the water at an edge with a jump at the surface (GPL-69); works with [ledge] off. */
    var climbOut: Boolean = true,
    /**
     * Animation clip (controller state request) per move state name, and per variant: SHIMMY_LEFT (shimmying left),
     * WALL_CLIMB_DOWN (climbing a wall down).
     */
    var animations: Map<String, String> = LinkedHashMap(DEFAULT_ANIMATIONS),
) : Component() {

    /** The move playing now. */
    @Transient var state: TraversalState = TraversalState.NONE
    /** Seconds into the move, in the move's own time (scaled by its rate). */
    @Transient var time: Float = 0f
    /** The vault playing now, null otherwise. */
    @Transient var plan: VaultPlan? = null
    /** Why the last vault the sensor offered did not start (null: the last one started). */
    @Transient var lastRefusal: VaultRefusal? = null
    /** The ledge held now (grab, hang, shimmy, climb up), null otherwise. */
    @Transient var hold: LedgeHold? = null
    /** The path of the grab or climb up playing now. */
    @Transient var path: MovePath? = null
    /** Why the last ledge grab or climb up did not start (null: it did). */
    @Transient var lastLedgeRefusal: LedgeRefusal? = null
    /** The sensor's last reading, for the inspector and debug draw. */
    @Transient var lastReading: TraversalResult = TraversalResult.NOTHING
    /** The sensor over the scene's physics (made by `TraversalStep`). */
    @Transient var sensor: TraversalSensor? = null
    /** The wall or ladder climbed now, null otherwise. */
    @Transient var climbHold: ClimbHold? = null
    /** The step-up, wall run or drop playing now. */
    @Transient var move: ClipMove? = null
    /** The variant of the state the animation plays (SHIMMY_LEFT, WALL_CLIMB_DOWN); blank: the state itself. */
    @Transient var pose: String = ""
    /** Why the last step-up or wall run did not start (null: it did). */
    @Transient var lastClimbRefusal: ClimbRefusal? = null
    /** Where moves find their clips (the Animator's, set by `TraversalSystem`); null: built-in paths. */
    @Transient var clipSource: MoveClipSource? = null
    /** Seconds left before the next catch in the air ([regrabDelay]). */
    @Transient var regrabIn: Float = 0f
    /** Where the move last put the feet: a body found far from it was teleported, which ends the move. */
    @Transient var placedFeet: Vector3f? = null
    /** Clips read from [clipSource], by clip name. */
    @Transient val clipCache: MutableMap<String, MoveClip?> = HashMap()

    /** What the animation plays: the state, or its variant ([pose]). */
    val poseName: String get() = pose.ifEmpty { state.name }

    /** The clip name [key] (a state or variant) asks for: [animations], else the default. */
    fun animationOf(key: String): String? = animations[key] ?: DEFAULT_ANIMATIONS[key]

    /** A move is playing: the body follows it, locomotion waits. */
    val active: Boolean get() = state != TraversalState.NONE

    override fun reset() {
        state = TraversalState.NONE
        time = 0f
        plan = null
        lastRefusal = null
        hold = null
        path = null
        lastLedgeRefusal = null
        lastReading = TraversalResult.NOTHING
        sensor?.reset()
        climbHold = null
        move = null
        pose = ""
        lastClimbRefusal = null
        regrabIn = 0f
        placedFeet = null
        clipCache.clear()
    }

    companion object {
        val DEFAULT_ANIMATIONS: Map<String, String> = mapOf(
            TraversalState.VAULT.name to "vault",
            TraversalState.GRAB.name to "ledge_grab",
            TraversalState.HANG.name to "hang",
            TraversalState.SHIMMY.name to "shimmy",
            TraversalState.CLIMB_UP.name to "climb_up",
            SHIMMY_LEFT to "shimmy_left",
            TraversalState.DROP.name to "ledge_drop",
            TraversalState.STEP_UP.name to "step_up",
            TraversalState.WALL_CLIMB.name to "wall_up",
            WALL_CLIMB_DOWN to "wall_down",
            TraversalState.LADDER.name to "ladder",
            TraversalState.WALL_RUN.name to "wall_run_climb",
        )

        /** Variants of states (keys of [animations]): shimmying left, climbing a wall down. */
        const val SHIMMY_LEFT = "SHIMMY_LEFT"
        const val WALL_CLIMB_DOWN = "WALL_CLIMB_DOWN"
    }
}
