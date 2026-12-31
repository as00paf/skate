package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.gameplay.DebugLines
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.IkProbes
import com.pafoid.skate.engine.physics3d.LedgeSearch
import com.pafoid.skate.engine.physics3d.ProbeHold
import kotlinx.serialization.Serializable
import org.joml.Vector3f
import kotlin.math.acos

enum class TraversalMove { NONE, STEP, VAULT, LEDGE }

enum class TraversalRefusal {
    /** Its top is above every band, or between them. */
    HEIGHT,

    /** Too far from the clip's contact: see [TraversalBands.distanceTolerance]. */
    DISTANCE,

    /** A box to vault in every other way, but the character stands too close for the clip: he can climb over it. */
    TOO_NEAR,

    /** More than [TraversalBands.maxYawDegrees] off square to its face. */
    YAW,

    /** Vault height, but its top goes on past [TraversalBands.vaultMaxDepth]. */
    DEPTH,

    NO_LANDING,
}

private const val MIN_BAND = 0.01f

/** Metres above and in front of the feet. */
@Serializable
data class TraversalBands(
    var reach: Float = 1.2f,
    /** Lower rises are flat ground. */
    var stepMinHeight: Float = 0.1f,
    var stepMaxHeight: Float = 0.45f,
    /** Where the step probe looks for the tread. */
    var stepReach: Float = 0.5f,
    var vaultMaxHeight: Float = 1.2f,
    var vaultMaxDepth: Float = 1f,
    /** Feet to the obstacle's face at the vault clip's hand plant. */
    var vaultContactDistance: Float = 0.8f,
    /** Behind the obstacle's far side. */
    var vaultLandingDistance: Float = 0.4f,
    var ledgeMaxHeight: Float = 2.2f,
    /** Feet to the wall at the ledge grab clip's contact. */
    var ledgeContactDistance: Float = 0.4f,
    /**
     * Fraction of the clip's contact distance (0.3: ± 30 %). A ledge has no near limit: a character touching the wall
     * stands its own radius from it, and the grab moves it out to the hang.
     */
    var distanceTolerance: Float = 0.3f,
    /** Degrees between the facing and the face normal. */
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

    /** An inspector edit can break the band order: positive reaches, steps under vaults under ledges, nothing negative. */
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

    fun ledgeSearch(): LedgeSearch = LedgeSearch(reach = reach, minHeight = stepMaxHeight, maxHeight = ledgeMaxHeight)
}

/** For NONE, [refusal] says why an obstacle ahead was not offered (null: nothing ahead). */
data class TraversalResult(
    val move: TraversalMove,
    /** STEP: the tread contact. VAULT / LEDGE: the point on the top edge facing the character. */
    val edge: Vector3f,
    /** Toward the character (up for a step). */
    val wallNormal: Vector3f,
    val height: Float,
    /** Square to the face (along the step direction for a step). */
    val distance: Float,
    val depth: Float = 0f,
    val landing: Vector3f? = null,
    val gameObject: GameObject? = null,
    val refusal: TraversalRefusal? = null,
) {
    companion object {
        val NOTHING = TraversalResult(TraversalMove.NONE, Vector3f(), Vector3f(0f, 1f, 0f), 0f, 0f)
    }
}

/**
 * Runs over [IkProbes], so it works on every backend and on a fake in tests. A vault or ledge is only offered near
 * its clip's authored contact, so the motion warp never stretches a clip visibly. [sense] holds the last move for
 * [TraversalBands.holdFrames] calls so a missed probe does not cancel it.
 */
class TraversalSensor(private val probes: IkProbes, bands: TraversalBands = TraversalBands()) {

    var bands: TraversalBands = bands
        set(value) {
            if (value.holdFrames != field.holdFrames) hold = ProbeHold(value.holdFrames)
            field = value
        }

    private var hold = ProbeHold<TraversalResult>(bands.holdFrames)

    /** Refusals included, for debug drawing. */
    var lastReading: TraversalResult = TraversalResult.NOTHING
        private set

    /** Null when there is none. */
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

    /** Without the hold. */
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
            ?.takeIf { !isStep(it.height) }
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
        val slack = bands.distanceTolerance * contact + EPSILON
        if (distance - contact > slack) return refuse(TraversalRefusal.DISTANCE)
        if (yaw > bands.maxYawDegrees + EPSILON) return refuse(TraversalRefusal.YAW)
        if (move == TraversalMove.LEDGE) return base.copy(move = move)

        val depth = depthOf(ledge.point, inward, u, layerMask, exclude) ?: return refuse(TraversalRefusal.DEPTH)
        val behind = Vector3f(ledge.point).fma(depth + bands.vaultLandingDistance, inward).fma(-ledge.height, u)
        val ground = probes.groundNormal(behind, u, above = ledge.height - LAND_TOP_GAP, below = bands.ledgeMaxHeight, layerMask = layerMask, exclude = exclude)
            ?: return refuse(TraversalRefusal.NO_LANDING)
        val vault = base.copy(move = move, depth = depth, landing = Vector3f(ground.point))
        val tooNear = contact - distance > slack
        return if (tooNear) vault.copy(move = TraversalMove.NONE, refusal = TraversalRefusal.TOO_NEAR) else vault
    }

    private fun isStep(height: Float): Boolean = height <= bands.stepMaxHeight + STEP_SLACK

    private fun step(origin: Vector3f, f: Vector3f, u: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?): TraversalResult {
        val ahead = Vector3f(origin).fma(bands.stepReach, f)
        val ground = probes.groundNormal(ahead, u, above = bands.stepMaxHeight + STEP_TOP_GAP, below = bands.stepMinHeight, maxSlopeDegrees = STEP_MAX_SLOPE, layerMask = layerMask, exclude = exclude)
            ?: return TraversalResult.NOTHING
        val rise = -ground.depth
        if (rise < bands.stepMinHeight) return TraversalResult.NOTHING
        val result = TraversalResult(TraversalMove.STEP, Vector3f(ground.point), Vector3f(ground.normal), rise, bands.stepReach, gameObject = ground.gameObject)
        return if (isStep(rise)) result else result.copy(move = TraversalMove.NONE, refusal = TraversalRefusal.HEIGHT)
    }

    /** Downward rays stepping over the top find where it ends; null past [TraversalBands.vaultMaxDepth]. */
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
        const val DEPTH_STEP = 0.1f
        /** The depth rays run from this far above the edge to this far below it. */
        const val DEPTH_PROBE = 0.1f
        /** So a tread at the step limit is still hit. */
        const val STEP_TOP_GAP = 0.05f

        /** Feet rest a little off the ground, which must not turn the highest step into a vault. */
        const val STEP_SLACK = 0.01f

        /** Starts under the obstacle's top, clear of it. */
        const val LAND_TOP_GAP = 0.05f
        /** Degrees. */
        const val STEP_MAX_SLOPE = 35f
    }
}

/**
 * What the sensor reads ahead, drawn while `TraversalComponent.debugDraw` is on. A refused obstacle is drawn in grey.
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

    fun collect(result: TraversalResult, origin: Vector3f, sink: DebugLines) {
        val color = colorOf(result) ?: return
        sink.line(Vector3f(origin), Vector3f(result.edge), color)
        cross(result.edge, color, sink)
        sink.line(Vector3f(result.edge), Vector3f(result.edge).fma(NORMAL_LENGTH, result.wallNormal), color)
        result.landing?.let {
            sink.line(Vector3f(result.edge), Vector3f(it), LANDING)
            cross(it, LANDING, sink)
        }
    }

    private fun cross(p: Vector3f, color: Vector3f, sink: DebugLines) {
        val s = CROSS_SIZE
        sink.line(Vector3f(p).add(-s, 0f, 0f), Vector3f(p).add(s, 0f, 0f), color)
        sink.line(Vector3f(p).add(0f, -s, 0f), Vector3f(p).add(0f, s, 0f), color)
        sink.line(Vector3f(p).add(0f, 0f, -s), Vector3f(p).add(0f, 0f, s), color)
    }
}
