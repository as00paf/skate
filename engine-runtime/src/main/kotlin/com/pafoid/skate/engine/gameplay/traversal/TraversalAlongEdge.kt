package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.components.TraversalComponent
import org.joml.Vector2f
import kotlin.math.abs
import kotlin.math.sign

/** How far he goes to the right, as a stick, where that does not hang on his own wall alone; else null. */
internal fun strafe(c: TraversalComponent, hold: LedgeHold, input: TraversalInput): Float? {
    val kept = c.keptWay
    val corner = hold.corner?.takeIf { it.turning }
    return when {
        kept != null -> kept.side * input.stick.length().coerceAtMost(1f)
        corner != null -> listOf(corner.left, corner.right).map { input.move.dot(it.right) }.maxByOrNull { abs(it) }
            ?.takeIf { abs(it) >= ALONG_AN_EDGE * input.move.length() && input.move.lengthSquared() > 0f }
        else -> null
    }
}

/** Cosine of 30 degrees. */
private const val ALONG_AN_EDGE = 0.86f

/** Along the edge and round its corners. Returns the metres the hands went. */
internal fun TraversalStep.along(
    c: TraversalComponent, body: TraversalBody, strafe: Float, input: TraversalInput, dt: Float,
): Float {
    val from = c.hold ?: return 0f
    val tuning = c.ledgeTuning
    val side = sign(strafe)
    val step = abs(strafe).coerceAtMost(1f) * tuning.shimmySpeed * dt
    val search = CornerSearch(from, side, tuning, probeOf(input))
    val ahead = if (from.corner == null) search.ahead(step) else EdgeAhead(from.corner, 0f)
    return ahead.corner?.let { round(c, body, it, side * step, input) } ?: straight(c, from, ahead, strafe, dt)
}

/** Along the edge up to what is [ahead]. Returns the metres the hands went. */
private fun straight(c: TraversalComponent, from: LedgeHold, ahead: EdgeAhead, strafe: Float, dt: Float): Float {
    val side = sign(strafe)
    val hold = if (ahead.room > from.left(side)) from else from.endingAt(side, from.offset + side * ahead.room)
    val before = from.offset
    hold.offset = LedgePlanner.shimmy(hold, strafe, c.ledgeTuning, dt).takeIf { (it - before) * side > 0f } ?: before
    c.hold = hold
    return abs(hold.offset - before)
}

/** [way] metres round [corner], + = right. Returns the metres the hands went. */
private fun round(
    c: TraversalComponent, body: TraversalBody, corner: LedgeCorner, way: Float, input: TraversalInput,
): Float {
    c.behindCorner = corner.outer
    if (c.keptWay == null) c.keptWay = KeptWay(sign(way), Vector2f(input.stick))
    val before = corner.at
    c.hold = corner.go(way, c.ledgeTuning).also { body.face(it.yaw) }
    return abs(corner.at - before)
}
