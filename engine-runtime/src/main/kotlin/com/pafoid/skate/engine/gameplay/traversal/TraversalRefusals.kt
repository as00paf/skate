package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.physics3d.IkProbes
import org.joml.Vector3f
import kotlin.math.abs

/** Why a character could not do a move, whatever the move. */
enum class MoveRefusalReason {
    TOO_HIGH,
    TOO_FAR,
    TOO_CLOSE,

    /** Not facing it squarely enough. */
    ANGLE,

    /** Its top goes on too far to vault over. */
    TOO_DEEP,

    /** The edge is too short for both hands. */
    TOO_NARROW,

    /** The run-up is too slow to run up the wall. */
    TOO_SLOW,

    /** Nothing to land on behind it. */
    NO_LANDING,

    /** No room above the edge for the hands, or on the top to stand. */
    NO_HEADROOM,

    /** Something else is in the way of the body. */
    BLOCKED,

    /** The move cannot be stretched as far as this place needs. */
    OUT_OF_REACH,
}

/** [move] is the state it would have started; [pressed] when a jump press asked for it. */
class MoveRefusal(val move: TraversalState, val reason: MoveRefusalReason, val pressed: Boolean)

internal fun TraversalComponent.refuse(move: TraversalState, reason: MoveRefusalReason?, input: TraversalInput) {
    if (reason != null) refusal = MoveRefusal(move, reason, input.jumpPressed)
}

internal val VaultRefusal.reason: MoveRefusalReason get() = when (this) {
    VaultRefusal.NO_LANDING -> MoveRefusalReason.NO_LANDING
    VaultRefusal.WARP -> MoveRefusalReason.OUT_OF_REACH
    VaultRefusal.BLOCKED -> MoveRefusalReason.BLOCKED
}

internal val LedgeRefusal.reason: MoveRefusalReason get() = when (this) {
    LedgeRefusal.EDGE_TOO_SHORT -> MoveRefusalReason.TOO_NARROW
    LedgeRefusal.BLOCKED -> MoveRefusalReason.BLOCKED
    LedgeRefusal.NO_ROOM -> MoveRefusalReason.NO_HEADROOM
}

internal val ClimbRefusal.reason: MoveRefusalReason get() = when (this) {
    ClimbRefusal.WARP -> MoveRefusalReason.OUT_OF_REACH
    ClimbRefusal.NO_ROOM -> MoveRefusalReason.NO_HEADROOM
}

private val TraversalRefusal.reason: MoveRefusalReason get() = when (this) {
    TraversalRefusal.HEIGHT -> MoveRefusalReason.TOO_HIGH
    TraversalRefusal.DISTANCE -> MoveRefusalReason.TOO_FAR
    TraversalRefusal.TOO_NEAR -> MoveRefusalReason.TOO_CLOSE
    TraversalRefusal.YAW -> MoveRefusalReason.ANGLE
    TraversalRefusal.DEPTH -> MoveRefusalReason.TOO_DEEP
    TraversalRefusal.NO_LANDING -> MoveRefusalReason.NO_LANDING
}

/**
 * After a jump press on the ground that started nothing: what is ahead and why it was not taken. [wallRun] looks for an
 * edge a run up the wall reaches.
 */
internal fun TraversalStep.refuseAhead(
    c: TraversalComponent, feet: Vector3f, input: TraversalInput, wallRun: () -> TraversalResult?,
) {
    val bands = c.bands.sanitized()
    val slow = c.wallRun && input.speed < c.climbTuning.wallRunSpeed && c.lastReading.move == TraversalMove.NONE &&
        wallRun()?.let { towards(input, it.wallNormal, c) } == true
    if (slow) {
        c.refuse(TraversalState.WALL_RUN, MoveRefusalReason.TOO_SLOW, input)
        return
    }
    val ahead = obstacleAhead(c.lastReading, feet, input, bands) ?: return
    val vaults = ahead.height <= bands.vaultMaxHeight
    val offered = if (vaults) c.vault else c.ledge
    if (offered) c.refuse(if (vaults) TraversalState.VAULT else TraversalState.GRAB, ahead.reason, input)
}

/** After a jump press at the water's surface: why [reading] is not an edge to climb out onto. */
internal fun TraversalStep.refuseClimbOut(
    c: TraversalComponent, reading: TraversalResult, feet: Vector3f, input: TraversalInput, maxHeight: Float,
) {
    val tooHigh = reading.move == TraversalMove.LEDGE && reading.height > maxHeight
    val ahead = obstacleAhead(reading, feet, input, c.bands.sanitized())
    c.refuse(TraversalState.CLIMB_UP, if (tooHigh) MoveRefusalReason.TOO_HIGH else ahead?.reason, input)
}

private class RefusedObstacle(val height: Float, val reason: MoveRefusalReason)

/** Null when nothing is refused ahead. The sensor sees no edge on a wall above its bands, nor under a low ceiling. */
private fun TraversalStep.obstacleAhead(
    reading: TraversalResult, feet: Vector3f, input: TraversalInput, bands: TraversalBands,
): RefusedObstacle? {
    val refusal = reading.refusal?.takeIf { it != TraversalRefusal.HEIGHT }
    return when {
        reading.move != TraversalMove.NONE -> null
        refusal != null -> RefusedObstacle(reading.height, refusal.reason)
        else -> coveredEdge(feet, input, bands)?.let { RefusedObstacle(it, MoveRefusalReason.NO_HEADROOM) }
            ?: wallAhead(feet, input, bands)
    }
}

/** A wall that goes on above the highest edge the character reaches. */
private fun TraversalStep.wallAhead(feet: Vector3f, input: TraversalInput, bands: TraversalBands): RefusedObstacle? {
    val above = Vector3f(feet).add(0f, bands.ledgeMaxHeight, 0f)
    val wall = probeOf(input).ray(above, Vector3f(above).fma(bands.reach, input.forward))
    return RefusedObstacle(Float.POSITIVE_INFINITY, MoveRefusalReason.TOO_HIGH)
        .takeIf { wall != null && abs(wall.normal.y) < WALL_MAX_UP }
}

/** Height of an edge with no room above it: looked for from lower and lower, to get under what covers it. */
private fun TraversalStep.coveredEdge(feet: Vector3f, input: TraversalInput, bands: TraversalBands): Float? {
    val probes = IkProbes(queries)
    val anyRoom = bands.ledgeSearch().copy(clearance = 0f)
    return generateSequence(anyRoom.maxHeight) { it - CEILING_STEP }.takeWhile { it > anyRoom.minHeight }
        .firstNotNullOfOrNull { top ->
            probes.findLedge(
                feet, input.forward, search = anyRoom.copy(maxHeight = top),
                layerMask = input.layerMask, exclude = input.exclude,
            )
        }?.height
}

private const val WALL_MAX_UP = 0.3f

/** Metres. */
private const val CEILING_STEP = 0.2f
