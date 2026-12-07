package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.ik.IkDebugSink
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.IkProbes
import com.pafoid.skate.engine.physics3d.LedgeSearch
import com.pafoid.skate.engine.physics3d.ProbeHold
import kotlinx.serialization.Serializable
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.acos

/** What is ahead of a moving character (ANI-33 §4.4). */
enum class TraversalMove { NONE, STEP, VAULT, LEDGE }

/** Why an obstacle ahead was not offered as a move. */
enum class TraversalRefusal {
    /** Its top is above every band (or between them). */
    HEIGHT,

    /** Too near or too far from where the move's clip makes contact (outside ± [TraversalBands.distanceTolerance]). */
    DISTANCE,

    /** Approached too far off square to its face (more than [TraversalBands.maxYawDegrees]). */
    YAW,

    /** Vault height, but too deep to clear: its top goes on past [TraversalBands.vaultMaxDepth]. */
    DEPTH,

    /** A vault with no ground to land on behind it. */
    NO_LANDING,
}

/**
 * The height and distance bands of [TraversalSensor] (ANI-33 §4.4, §6), in metres above and in front of the probe
 * origin (the feet). Serializable, so a `TraversalComponent` can carry and edit them.
 */
@Serializable
data class TraversalBands(
    /** How far ahead the sensor looks for an edge. */
    var reach: Float = 1.2f,
    /** A rise ahead lower than this is flat ground. */
    var stepMinHeight: Float = 0.1f,
    /** Highest step; above it an obstacle is a vault or a ledge. */
    var stepMaxHeight: Float = 0.45f,
    /** Where the step probe looks for the tread, ahead of the origin. */
    var stepReach: Float = 0.5f,
    /** Highest vault; from [stepMaxHeight] up to here is vaultable. */
    var vaultMaxHeight: Float = 1.2f,
    /** Deepest obstacle that can be vaulted over. */
    var vaultMaxDepth: Float = 1f,
    /** Distance from the feet to the obstacle's face at the vault clip's hand plant. */
    var vaultContactDistance: Float = 0.8f,
    /** How far behind the obstacle's far side the vault lands. */
    var vaultLandingDistance: Float = 0.4f,
    /** Highest ledge that can be grabbed; from [vaultMaxHeight] up to here is a ledge. */
    var ledgeMaxHeight: Float = 2.2f,
    /** Distance from the feet to the wall at the ledge grab clip's contact. */
    var ledgeContactDistance: Float = 0.4f,
    /** Accepted distance error, as a fraction of the clip's contact distance (0.3: ± 30 %). */
    var distanceTolerance: Float = 0.3f,
    /** Largest angle between the facing and the obstacle's face normal, in degrees. */
    var maxYawDegrees: Float = 45f,
    /** Calls a found move is kept after the probe loses it. */
    var holdFrames: Int = 3,
) {
    init {
        require(reach > 0f && stepReach > 0f) { "reach and stepReach must be positive" }
        require(stepMinHeight in 0f..stepMaxHeight) { "stepMinHeight must be between 0 and stepMaxHeight" }
        require(stepMaxHeight < vaultMaxHeight && vaultMaxHeight <= ledgeMaxHeight) { "bands must rise: step < vault <= ledge" }
        require(vaultMaxDepth > 0f && distanceTolerance >= 0f && holdFrames >= 0) { "depth, tolerance and hold must not be negative" }
    }

    /**
     * These bands made valid (an inspector edit can break the order): positive reaches, steps under vaults under
     * ledges, no negative depth, tolerance or hold.
     */
    fun sanitized(): TraversalBands {
        val stepMax = stepMaxHeight.coerceAtLeast(MIN_BAND)
        val vaultMax = vaultMaxHeight.coerceAtLeast(stepMax + MIN_BAND)
        return TraversalBands(
            reach = reach.coerceAtLeast(MIN_BAND), stepMinHeight = stepMinHeight.coerceIn(0f, stepMax), stepMaxHeight = stepMax,
            stepReach = stepReach.coerceAtLeast(MIN_BAND), vaultMaxHeight = vaultMax, vaultMaxDepth = vaultMaxDepth.coerceAtLeast(MIN_BAND),
            vaultContactDistance = vaultContactDistance.coerceAtLeast(0f), vaultLandingDistance = vaultLandingDistance.coerceAtLeast(0f),
            ledgeMaxHeight = ledgeMaxHeight.coerceAtLeast(vaultMax), ledgeContactDistance = ledgeContactDistance.coerceAtLeast(0f),
            distanceTolerance = distanceTolerance.coerceAtLeast(0f), maxYawDegrees = maxYawDegrees.coerceIn(0f, 90f),
            holdFrames = holdFrames.coerceAtLeast(0),
        )
    }

    /** The ledge search covering the vault and ledge bands. */
    fun ledgeSearch(): LedgeSearch = LedgeSearch(reach = reach, minHeight = stepMaxHeight, maxHeight = ledgeMaxHeight)

    private companion object {
        /** Smallest reach, band height or depth (m). */
        const val MIN_BAND = 0.01f
    }
}

/**
 * One reading of [TraversalSensor]. For a [TraversalMove.NONE] reading, [refusal] says why an obstacle ahead was not
 * offered (null: nothing ahead), and the points describe that obstacle when there was one.
 */
data class TraversalResult(
    val move: TraversalMove,
    /** STEP: the tread contact. VAULT / LEDGE: the point on the top edge facing the character. */
    val edge: Vector3f,
    /** The face's normal, pointing back at the character (up for a step). */
    val wallNormal: Vector3f,
    /** Height of [edge] above the origin. */
    val height: Float,
    /** Distance from the origin to the face, square to it (along the step direction for a step). */
    val distance: Float,
    /** VAULT: how deep the obstacle is; 0 otherwise. */
    val depth: Float = 0f,
    /** VAULT: where the feet land behind the obstacle. */
    val landing: Vector3f? = null,
    val gameObject: GameObject? = null,
    val refusal: TraversalRefusal? = null,
) {
    companion object {
        val NOTHING = TraversalResult(TraversalMove.NONE, Vector3f(), Vector3f(0f, 1f, 0f), 0f, 0f)
    }
}

/**
 * Classifies what is ahead of a character into STEP, VAULT, LEDGE or NONE (ANI-33 §4.4, slice i4), over PHY-35's
 * [IkProbes], so it runs on every backend and on a fake in tests. Game-agnostic: a traversal system asks it each step
 * and starts the move.
 *
 * - An edge between [TraversalBands.stepMaxHeight] and [TraversalBands.vaultMaxHeight] is a VAULT when the obstacle is
 *   at most [TraversalBands.vaultMaxDepth] deep and there is ground behind it; from there to
 *   [TraversalBands.ledgeMaxHeight] it is a LEDGE to grab.
 * - Without such an edge, a rise between [TraversalBands.stepMinHeight] and [TraversalBands.stepMaxHeight] at
 *   [TraversalBands.stepReach] is a STEP.
 * - A vault or ledge is only offered near its clip's authored contact (ANI-33 §6: ± 30 % in distance, ± 45° in yaw),
 *   so the motion warp never stretches a clip visibly.
 *
 * [sense] keeps the last move for [TraversalBands.holdFrames] calls when it flickers out, so a missed probe does not
 * cancel a move.
 */
class TraversalSensor(private val probes: IkProbes, bands: TraversalBands = TraversalBands()) {

    var bands: TraversalBands = bands
        set(value) {
            if (value.holdFrames != field.holdFrames) hold = ProbeHold(value.holdFrames)
            field = value
        }

    private var hold = ProbeHold<TraversalResult>(bands.holdFrames)

    /** The latest unheld reading, refusals included (for debug drawing). */
    var lastReading: TraversalResult = TraversalResult.NOTHING
        private set

    /** The move ahead now, or the last one while it is held; null when there is none. */
    fun sense(
        origin: Vector3f,
        forward: Vector3f,
        up: Vector3f = IkProbes.UP,
        layerMask: Int = ALL_LAYERS,
        exclude: IPhysicsBody3D? = null,
    ): TraversalResult? {
        lastReading = classify(origin, forward, up, layerMask, exclude)
        return hold.update(lastReading.takeIf { it.move != TraversalMove.NONE })
    }

    fun reset() {
        hold.reset()
        lastReading = TraversalResult.NOTHING
    }

    /** One reading, without the hold. */
    fun classify(
        origin: Vector3f,
        forward: Vector3f,
        up: Vector3f = IkProbes.UP,
        layerMask: Int = ALL_LAYERS,
        exclude: IPhysicsBody3D? = null,
    ): TraversalResult {
        val u = Vector3f(up).normalize()
        val f = Vector3f(forward).sub(Vector3f(u).mul(forward.dot(u)))
        if (f.lengthSquared() < EPSILON) return TraversalResult.NOTHING
        f.normalize()

        val ledge = probes.findLedge(origin, f, u, bands.ledgeSearch(), layerMask, exclude)
        if (ledge == null) return step(origin, f, u, layerMask, exclude)

        val inward = Vector3f(ledge.wallNormal).negate()
        val distance = Vector3f(ledge.point).sub(origin).dot(inward)
        val yaw = Math.toDegrees(acos(f.dot(flat(inward, u)).coerceIn(-1f, 1f).toDouble())).toFloat()
        val base = TraversalResult(TraversalMove.NONE, Vector3f(ledge.point), Vector3f(ledge.wallNormal), ledge.height, distance, gameObject = ledge.gameObject)
        fun refuse(why: TraversalRefusal) = base.copy(refusal = why)

        val move = when {
            ledge.height <= bands.vaultMaxHeight -> TraversalMove.VAULT
            ledge.height <= bands.ledgeMaxHeight -> TraversalMove.LEDGE
            else -> return refuse(TraversalRefusal.HEIGHT)
        }
        val contact = if (move == TraversalMove.VAULT) bands.vaultContactDistance else bands.ledgeContactDistance
        if (abs(distance - contact) > bands.distanceTolerance * contact + EPSILON) return refuse(TraversalRefusal.DISTANCE)
        if (yaw > bands.maxYawDegrees + EPSILON) return refuse(TraversalRefusal.YAW)
        if (move == TraversalMove.LEDGE) return base.copy(move = move)

        val depth = depthOf(ledge.point, inward, u, layerMask, exclude) ?: return refuse(TraversalRefusal.DEPTH)
        val behind = Vector3f(ledge.point).fma(depth + bands.vaultLandingDistance, inward).fma(-ledge.height, u)
        val ground = probes.groundNormal(behind, u, above = ledge.height - LAND_TOP_GAP, below = bands.ledgeMaxHeight, layerMask = layerMask, exclude = exclude)
            ?: return refuse(TraversalRefusal.NO_LANDING)
        return base.copy(move = move, depth = depth, landing = Vector3f(ground.point))
    }

    /** A tread between the step bands at [TraversalBands.stepReach] ahead, or nothing. */
    private fun step(origin: Vector3f, f: Vector3f, u: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?): TraversalResult {
        val ahead = Vector3f(origin).fma(bands.stepReach, f)
        val ground = probes.groundNormal(ahead, u, above = bands.stepMaxHeight + STEP_TOP_GAP, below = bands.stepMinHeight, maxSlopeDegrees = STEP_MAX_SLOPE, layerMask = layerMask, exclude = exclude)
            ?: return TraversalResult.NOTHING
        val rise = -ground.depth
        if (rise < bands.stepMinHeight) return TraversalResult.NOTHING
        val result = TraversalResult(TraversalMove.STEP, Vector3f(ground.point), Vector3f(ground.normal), rise, bands.stepReach, gameObject = ground.gameObject)
        return if (rise <= bands.stepMaxHeight) result else result.copy(move = TraversalMove.NONE, refusal = TraversalRefusal.HEIGHT)
    }

    /**
     * How deep the obstacle under [edge] is along [inward]: downward rays stepping over its top find where it ends.
     * Null when it goes on past [TraversalBands.vaultMaxDepth].
     */
    private fun depthOf(edge: Vector3f, inward: Vector3f, u: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?): Float? {
        var d = DEPTH_STEP
        while (d <= bands.vaultMaxDepth + DEPTH_STEP + EPSILON) {
            val over = Vector3f(edge).fma(d, inward)
            val top = probes.groundNormal(over, u, above = DEPTH_PROBE, below = DEPTH_PROBE, layerMask = layerMask, exclude = exclude)
            if (top == null) return if (d - DEPTH_STEP <= bands.vaultMaxDepth + EPSILON) d - DEPTH_STEP / 2f else null
            d += DEPTH_STEP
        }
        return null
    }

    private fun flat(v: Vector3f, u: Vector3f): Vector3f = Vector3f(v).sub(Vector3f(u).mul(v.dot(u))).normalize()

    private companion object {
        const val EPSILON = 1e-4f
        /** Spacing of the rays that measure an obstacle's depth. */
        const val DEPTH_STEP = 0.1f
        /** Those rays run from this far above the edge to this far below it. */
        const val DEPTH_PROBE = 0.1f
        /** The step probe starts this far above the highest step, so a tread at the limit is still hit. */
        const val STEP_TOP_GAP = 0.05f
        /** The landing probe starts this far under the obstacle's top, clear of it. */
        const val LAND_TOP_GAP = 0.05f
        /** Steepest tread that counts as a step. */
        const val STEP_MAX_SLOPE = 35f
    }
}

/**
 * Debug lines for a [TraversalResult] (shown with the IK debug toggle, ANI-31): the line from the feet to the edge,
 * a cross on the edge in the move's colour, the face normal, and the landing point of a vault. A refused obstacle is
 * drawn in grey.
 */
object TraversalDebugDraw {
    val STEP = Vector3f(0.3f, 0.8f, 1f)
    val VAULT = Vector3f(1f, 0.6f, 0.1f)
    val LEDGE = Vector3f(0.2f, 1f, 0.4f)
    val REFUSED = Vector3f(0.5f, 0.5f, 0.5f)
    val LANDING = Vector3f(1f, 1f, 0f)
    const val CROSS_SIZE = 0.08f
    const val NORMAL_LENGTH = 0.3f

    fun colorOf(result: TraversalResult): Vector3f? = when (result.move) {
        TraversalMove.STEP -> STEP
        TraversalMove.VAULT -> VAULT
        TraversalMove.LEDGE -> LEDGE
        TraversalMove.NONE -> if (result.refusal != null) REFUSED else null
    }

    fun collect(result: TraversalResult, origin: Vector3f, sink: IkDebugSink) {
        val color = colorOf(result) ?: return
        sink.line(Vector3f(origin), Vector3f(result.edge), color)
        cross(result.edge, color, sink)
        sink.line(Vector3f(result.edge), Vector3f(result.edge).fma(NORMAL_LENGTH, result.wallNormal), color)
        result.landing?.let {
            sink.line(Vector3f(result.edge), Vector3f(it), LANDING)
            cross(it, LANDING, sink)
        }
    }

    private fun cross(p: Vector3f, color: Vector3f, sink: IkDebugSink) {
        val s = CROSS_SIZE
        sink.line(Vector3f(p).add(-s, 0f, 0f), Vector3f(p).add(s, 0f, 0f), color)
        sink.line(Vector3f(p).add(0f, -s, 0f), Vector3f(p).add(0f, s, 0f), color)
        sink.line(Vector3f(p).add(0f, 0f, -s), Vector3f(p).add(0f, 0f, s), color)
    }
}
