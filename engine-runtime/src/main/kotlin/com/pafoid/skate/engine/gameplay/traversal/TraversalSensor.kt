package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.gameplay.DebugLines
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.IkProbes
import com.pafoid.skate.engine.physics3d.LedgeEdge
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
    /** Feet to the obstacle's face where a walking vault starts best. */
    var vaultContactDistance: Float = 0.8f,
    /** Behind the obstacle's far side, at the least. */
    var vaultLandingDistance: Float = 0.4f,
    /** Seconds of run before the face: from there a run takes off when that is farther out than the contact. */
    var vaultRunUp: Float = 0.2f,
    /** Seconds of run behind the far side: how far out a run lands, with room for it. */
    var vaultRunOut: Float = 0.32f,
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
            vaultRunUp = vaultRunUp.coerceAtLeast(0f), vaultRunOut = vaultRunOut.coerceAtLeast(0f),
            ledgeMaxHeight = ledgeMaxHeight.coerceAtLeast(vaultMax), ledgeContactDistance = ledgeContactDistance.coerceAtLeast(0f),
            distanceTolerance = distanceTolerance.coerceAtLeast(0f), maxYawDegrees = maxYawDegrees.coerceIn(0f, 90f),
            holdFrames = holdFrames.coerceAtLeast(0),
        )
    }

    fun ledgeSearch(speed: Float = 0f): LedgeSearch =
        LedgeSearch(reach = maxOf(reach, speed * vaultRunUp), minHeight = stepMaxHeight, maxHeight = ledgeMaxHeight)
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
    /** VAULT: right behind the obstacle, when [landing] is farther out. */
    val nearLanding: Vector3f? = null,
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

    /** m/s ahead: a run vaults from farther out, and lands farther out. */
    var speed = 0f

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

        val ledge = probes.findLedge(origin, f, u, bands.ledgeSearch(speed), layerMask, exclude)
            ?.takeIf { counts(it, Vector3f(it.point).sub(origin).dot(f)) }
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
        val runUp = if (move == TraversalMove.VAULT) speed * bands.vaultRunUp else 0f
        if (distance > maxOf(contact + slack, runUp)) return refuse(TraversalRefusal.DISTANCE)
        if (yaw > bands.maxYawDegrees + EPSILON) return refuse(TraversalRefusal.YAW)
        if (move == TraversalMove.LEDGE) return base.copy(move = move)

        val vault = vaultOver(base, inward, u, layerMask, exclude)
        val tooNear = vault.refusal == null && contact - distance > slack
        return if (tooNear) vault.copy(move = TraversalMove.NONE, refusal = TraversalRefusal.TOO_NEAR) else vault
    }

    /**
     * Not a step, and only what can be vaulted is seen farther out than the reach. Bars over that height are hung from,
     * not climbed onto.
     */
    private fun counts(ledge: LedgeEdge, distance: Float): Boolean {
        val vaults = ledge.height <= bands.vaultMaxHeight
        val isLedge = distance <= bands.reach && OverheadPlanner.overheadOf(ledge.gameObject) == null
        return !isStep(ledge.height) && (vaults || isLedge)
    }

    /** [seen] with how deep it is and where the vault lands, or why it cannot be vaulted. */
    private fun vaultOver(
        seen: TraversalResult, inward: Vector3f, u: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?,
    ): TraversalResult {
        val depth = depthOf(seen.edge, inward, u, layerMask, exclude)
        val behind = Vector3f(seen.edge).fma((depth ?: 0f) + bands.vaultLandingDistance, inward).fma(-seen.height, u)
        val ground = probes.groundNormal(
            behind, u, above = seen.height - LAND_TOP_GAP, below = bands.ledgeMaxHeight,
            layerMask = layerMask, exclude = exclude,
        )
        if (depth == null || ground == null) {
            return seen.copy(refusal = if (depth == null) TraversalRefusal.DEPTH else TraversalRefusal.NO_LANDING)
        }
        val near = Vector3f(ground.point)
        val far = farLanding(near, inward, u, layerMask, exclude)
        return seen.copy(
            move = TraversalMove.VAULT, depth = depth, landing = far ?: near, nearLanding = near.takeIf { far != null },
        )
    }

    /**
     * As far out as [speed] carries him, on the same floor and with room left to vault the next obstacle; null when
     * that is no farther than [near].
     */
    private fun farLanding(
        near: Vector3f, inward: Vector3f, u: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?,
    ): Vector3f? {
        val wanted = speed * bands.vaultRunOut - bands.vaultLandingDistance
        val clear = wanted + bands.vaultContactDistance
        val from = Vector3f(near).fma(bands.stepMaxHeight, u)
        val free = probes.freeAhead(from, inward, clear, layerMask, exclude)
        val farther = minOf(wanted, free - bands.vaultContactDistance)
        if (farther < MIN_FARTHER) return null
        val at = Vector3f(near).fma(farther, inward)
        return probes.groundNormal(
            at, u, above = bands.stepMaxHeight, below = bands.stepMaxHeight, layerMask = layerMask, exclude = exclude,
        )?.point?.let(::Vector3f)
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

        /** Metres. */
        const val MIN_FARTHER = 0.05f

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
