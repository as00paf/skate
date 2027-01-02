package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.traversal.Approach
import com.pafoid.skate.engine.gameplay.traversal.BarHold
import com.pafoid.skate.engine.gameplay.traversal.CaughtHang
import com.pafoid.skate.engine.gameplay.traversal.ClimbHold
import com.pafoid.skate.engine.gameplay.traversal.ClimbRefusal
import com.pafoid.skate.engine.gameplay.traversal.ClimbTuning
import com.pafoid.skate.engine.gameplay.traversal.ClipMove
import com.pafoid.skate.engine.gameplay.traversal.EdgeHands
import com.pafoid.skate.engine.gameplay.traversal.GetDown
import com.pafoid.skate.engine.gameplay.traversal.GetDownTuning
import com.pafoid.skate.engine.gameplay.traversal.HeadLookTuning
import com.pafoid.skate.engine.gameplay.traversal.HeldKeys
import com.pafoid.skate.engine.gameplay.traversal.HoldCarrier
import com.pafoid.skate.engine.gameplay.traversal.Hop
import com.pafoid.skate.engine.gameplay.traversal.HopTuning
import com.pafoid.skate.engine.gameplay.traversal.JumpBack
import com.pafoid.skate.engine.gameplay.traversal.JumpBackTuning
import com.pafoid.skate.engine.gameplay.traversal.KeptWay
import com.pafoid.skate.engine.gameplay.traversal.LedgeHold
import com.pafoid.skate.engine.gameplay.traversal.LedgeRefusal
import com.pafoid.skate.engine.gameplay.traversal.LedgeTuning
import com.pafoid.skate.engine.gameplay.traversal.LeftHold
import com.pafoid.skate.engine.gameplay.traversal.MoveClip
import com.pafoid.skate.engine.gameplay.traversal.MoveClipSource
import com.pafoid.skate.engine.gameplay.traversal.MovePath
import com.pafoid.skate.engine.gameplay.traversal.MoveRefusal
import com.pafoid.skate.engine.gameplay.traversal.OverheadTuning
import com.pafoid.skate.engine.gameplay.traversal.PressMemory
import com.pafoid.skate.engine.gameplay.traversal.SideRun
import com.pafoid.skate.engine.gameplay.traversal.SideWallRunTuning
import com.pafoid.skate.engine.gameplay.traversal.TraversalBands
import com.pafoid.skate.engine.gameplay.traversal.TraversalGoal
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
 * While a move plays the body is kinematic and follows the move, and on-foot locomotion waits. Each move follows its
 * clip's root movement when the Animator has the clip ([animations]), bent onto the obstacle by the clip's warp
 * windows; without the clip it follows a built-in path with the clip's measurements.
 */
@Suppress("LongParameterList")
@Serializable
class TraversalComponent(
    var vault: Boolean = true,
    var autoVault: Boolean = true,
    /** Horizontal speed (m/s) from which running into a box vaults on its own; at a walk, jump to vault. */
    @Range(min = 0.0) var autoVaultSpeed: Float = 5f,
    var bands: TraversalBands = TraversalBands(),
    var vaultTuning: VaultTuning = VaultTuning(),
    var ledge: Boolean = true,
    var ledgeTuning: LedgeTuning = LedgeTuning(),
    /** In the air (a jump, a fall), a ledge at hand height ahead is caught without a press. */
    var airGrab: Boolean = true,
    /** Seconds after he lets go of something before he can catch the same thing again; anything else at once. */
    @Range(min = 0.0, max = 5.0) var regrabDelay: Float = 0.5f,
    /** Seconds: a jump or crouch pressed this long before a move ends works when it ends. */
    @Range(min = 0.0, max = 2.0) var pressMemory: Float = 0.3f,
    var stepUp: Boolean = true,
    var wallRun: Boolean = true,
    var jumpBack: JumpBackTuning = JumpBackTuning(),
    var hop: HopTuning = HopTuning(),
    var getDown: GetDownTuning = GetDownTuning(),
    /** In the air beside a wall, on with [wallRun]. */
    var sideWallRun: SideWallRunTuning = SideWallRunTuning(),
    var climb: Boolean = true,
    var climbTuning: ClimbTuning = ClimbTuning(),
    /** Monkey bars and swing bars (Climbable BARS and SWING); on with [climb]. */
    var overheadTuning: OverheadTuning = OverheadTuning(),
    /** Works with [ledge] off. */
    var climbOut: Boolean = true,
    /** Drives the `look` IK goal (`IkPreset.PARKOUR`). */
    var headLook: HeadLookTuning = HeadLookTuning(),
    /**
     * Animation clip (controller state request) per move state name, and per variant (the defaults hold the states with
     * a shipped clip; the [UNCLIPPED] ones keep the current clip until mapped here): SHIMMY_LEFT (shimmying left),
     * HANG_BRACED, SHIMMY_BRACED and SHIMMY_BRACED_LEFT (the same with wall under the feet, which are on it),
     * WALL_CLIMB_DOWN (climbing a wall down), WALL_SIDE and WALL_SIDE_LEFT (along it, to the right and left),
     * POLE_SLIDE (sliding down a pole), WALL_RUN_SIDE_LEFT (the wall on the
     * left), HOP_UP, HOP_RIGHT and HOP_LEFT (to a ledge above, and to one beside), GET_DOWN_LADDER (from the
     * top onto a ladder). On a pole IK places the hands and feet, and the clip only poses the rest.
     */
    var animations: Map<String, String> = LinkedHashMap(DEFAULT_ANIMATIONS),
) : Component() {

    /** Draws what the sensor reads ahead (step, vault or ledge, the landing, refusals in grey) while in Play. */
    var debugDraw: Boolean = false

    @Transient var state: TraversalState = TraversalState.NONE

    /** Seconds into the move, in the move's own time (scaled by its rate); metres along the edge in a SHIMMY. */
    @Transient var time: Float = 0f
    @Transient var plan: VaultPlan? = null
    @Transient var lastRefusal: VaultRefusal? = null
    @Transient var hold: LedgeHold? = null

    /** Since he went round a corner with the stick held; null: the stick goes by the wall he is on. */
    @Transient internal var keptWay: KeptWay? = null

    /** The last corner he went round on this edge was an outer one: what he hangs on hides him from where he was. */
    @Transient var behindCorner: Boolean = false

    @Transient var path: MovePath? = null
    @Transient var lastLedgeRefusal: LedgeRefusal? = null
    @Transient var lastReading: TraversalResult = TraversalResult.NOTHING
    @Transient var sensor: TraversalSensor? = null
    @Transient var climbHold: ClimbHold? = null
    @Transient var move: ClipMove? = null
    @Transient var pose: String = ""
    @Transient var lastClimbRefusal: ClimbRefusal? = null

    /** This frame's; null when no move was refused. */
    @Transient var refusal: MoveRefusal? = null

    @Transient var clipSource: MoveClipSource? = null
    @Transient var regrabIn: Float = 0f

    /** What he let go of last; null: unknown, and then nothing is caught under [regrabIn]. */
    @Transient internal var left: LeftHold? = null

    @Transient var jump: JumpBack? = null

    /** While he hops, and [hold] is the ledge he goes to. */
    @Transient var hopping: Hop? = null

    /** While he gets down from the top of an edge. */
    @Transient var descent: GetDown? = null

    @Transient internal var heldKeys: HeldKeys? = null

    /** Radians the move turned the body at once, for the Animator, which then sets it back to 0. */
    @Transient internal var bodyTurned: Float = 0f

    /** World, unit: the stick as he jumped back, when it pointed at the wall. It steers nothing until it is moved. */
    @Transient var heldStick: Vector3f? = null

    /** A body found far from where the move last put the feet was teleported, which ends the move. */
    @Transient var placedFeet: Vector3f? = null

    /** Set by a move that starts: how the body comes to it. */
    @Transient var approach: Approach? = null

    /** Where the hands and feet last held a wall or a ladder: a climb onto its top takes them from there. */
    @Transient var grips: List<TraversalGoal> = emptyList()

    @Transient internal val edgeHands = EdgeHands()

    /** While he grabs an edge: the hang he goes into. */
    @Transient internal var catches: CaughtHang? = null

    /** How fast he left the last move, seen from the object it was played on; null when it was broken off. */
    @Transient var exit: Vector3f? = null

    @Transient val presses = PressMemory()

    @Transient val clipCache: MutableMap<String, MoveClip?> = HashMap()

    @Transient var barHold: BarHold? = null

    @Transient var sideRun: SideRun? = null

    /** Follows the object the move is played on. */
    @Transient val carrier: HoldCarrier = HoldCarrier()

    /** Free height above the feet (m), NaN when open; read by on-foot locomotion to crawl. */
    @Transient var overhead: Float = Float.NaN

    /** Width of the ground across the heading (m), NaN when wide; read by on-foot locomotion to balance. */
    @Transient var groundWidth: Float = Float.NaN

    val poseName: String get() = pose.ifEmpty { state.name }

    /** The clip's stand-in, for an Animator without it. */
    fun standInFor(key: String): String? = STAND_INS[key]?.let(::animationOf)

    fun animationOf(key: String): String? = animations[key] ?: DEFAULT_ANIMATIONS[key]

    val active: Boolean get() = state != TraversalState.NONE

    override fun reset() {
        state = TraversalState.NONE
        time = 0f
        plan = null
        lastRefusal = null
        hold = null
        keptWay = null
        behindCorner = false
        path = null
        lastLedgeRefusal = null
        lastReading = TraversalResult.NOTHING
        sensor?.reset()
        climbHold = null
        barHold = null
        sideRun = null
        carrier.hold(null)
        move = null
        pose = ""
        lastClimbRefusal = null
        refusal = null
        regrabIn = 0f
        left = null
        jump = null
        hopping = null
        descent = null
        heldKeys = null
        bodyTurned = 0f
        heldStick = null
        placedFeet = null
        approach = null
        grips = emptyList()
        edgeHands.clear()
        catches = null
        exit = null
        presses.clear()
        clipCache.clear()
        overhead = Float.NaN
        groundWidth = Float.NaN
    }

    companion object {
        val DEFAULT_ANIMATIONS: Map<String, String> = mapOf(
            TraversalState.VAULT.name to "vault",
            TraversalState.GRAB.name to "ledge_grab",
            TraversalState.HANG.name to "hang",
            TraversalState.SHIMMY.name to "shimmy",
            TraversalState.CLIMB_UP.name to "climb_up",
            SHIMMY_LEFT to "shimmy_left",
            HANG_BRACED to "braced_hang",
            SHIMMY_BRACED to "braced_shimmy_right",
            SHIMMY_BRACED_LEFT to "braced_shimmy_left",
            TraversalState.DROP.name to "ledge_drop",
            TraversalState.STEP_UP.name to "step_up",
            TraversalState.WALL_CLIMB.name to "wall_up",
            WALL_CLIMB_DOWN to "wall_down",
            WALL_SIDE to "wall_side_right",
            WALL_SIDE_LEFT to "wall_side_left",
            TraversalState.LADDER.name to "ladder",
            TraversalState.WALL_RUN.name to "wall_run_climb",
            TraversalState.WALL_RUN_SIDE.name to "wall_run_right",
            WALL_RUN_SIDE_LEFT to "wall_run_left",
            TraversalState.JUMP_BACK.name to "jump_back",
            HOP_UP to "hop_up",
            HOP_RIGHT to "hop_beside_right",
            HOP_LEFT to "hop_beside_left",
            TraversalState.GET_DOWN.name to "get_down",
            GET_DOWN_LADDER to "get_down_ladder",
            TraversalState.BARS.name to "monkey_bars",
            TraversalState.POLE.name to "ladder",
            POLE_SLIDE to "ladder",
        )

        const val SHIMMY_LEFT = "SHIMMY_LEFT"

        /** With the feet on the wall under the edge. Without its clip he hangs free, as he does where there is none. */
        const val HANG_BRACED = "HANG_BRACED"
        const val SHIMMY_BRACED = "SHIMMY_BRACED"
        const val SHIMMY_BRACED_LEFT = "SHIMMY_BRACED_LEFT"
        const val WALL_CLIMB_DOWN = "WALL_CLIMB_DOWN"
        const val WALL_SIDE = "WALL_SIDE"
        const val WALL_SIDE_LEFT = "WALL_SIDE_LEFT"
        const val POLE_SLIDE = "POLE_SLIDE"
        const val WALL_RUN_SIDE_LEFT = "WALL_RUN_SIDE_LEFT"
        const val HOP_UP = "HOP_UP"
        const val HOP_RIGHT = "HOP_RIGHT"
        const val HOP_LEFT = "HOP_LEFT"
        const val GET_DOWN_LADDER = "GET_DOWN_LADDER"

        private val STAND_INS = mapOf(TraversalState.JUMP_BACK.name to TraversalState.DROP.name)

        /** No engine clip yet. */
        val UNCLIPPED: Set<String> = setOf(TraversalState.SWING.name)
    }
}
