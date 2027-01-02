package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.components.TraversalComponent
import org.joml.Vector3f
import kotlin.math.abs

/**
 * On a ledge. The stick away, or crouch, lets go; with a jump it is a jump back. A jump hops to a ledge in reach above,
 * or beside with the stick sideways. Else a jump or the stick toward the wall climbs up, the stick sideways shimmies.
 */
internal fun TraversalStep.hanging(
    c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float,
): TraversalEvent {
    val hold = c.hold ?: return finish(c, body, null, null)
    val threshold = c.ledgeTuning.stickThreshold
    c.keptWay = c.keptWay?.after(input.stick, threshold)
    val strafe = strafe(c, hold, input)
    val push = if (strafe == null) -input.move.dot(hold.normal) else 0f
    val along = strafe ?: input.move.dot(hold.right)
    val way = if (input.jumpPressed) hopWay(along, push, threshold) else null
    return when {
        input.dropPressed || push <= -threshold && !input.jumpPressed -> letGo(c, body, hold, dt)
        leaves(c, body, hold, push, way, input, dt) -> TraversalEvent.MOVING
        input.jumpPressed -> stay(c, body, hold, dt, TraversalEvent.REFUSED)
        else -> shimmy(c, body, along, input, dt)
    }
}

/** Jumps back, hops the [way] a jump press asks for or climbs up. The stick pushes with [push], + = into the wall. */
@Suppress("LongParameterList")
private fun TraversalStep.leaves(
    c: TraversalComponent, body: TraversalBody, hold: LedgeHold, push: Float, way: HopWay?, input: TraversalInput,
    dt: Float,
): Boolean {
    val threshold = c.ledgeTuning.stickThreshold
    return when {
        push <= -threshold -> jumpBack(c, body, input, dt)
        way != null && hop(c, body, hold, way, input) -> true.also { grabbing(c, body, input, dt) }
        way == HopWay.RIGHT || way == HopWay.LEFT -> {
            c.refuse(TraversalState.HOP, MoveRefusalReason.OUT_OF_REACH, input)
            false
        }
        way != null || push >= threshold -> climbUp(c, body, hold, input, dt)
        else -> false
    }
}

private fun TraversalStep.stay(
    c: TraversalComponent, body: TraversalBody, hold: LedgeHold, dt: Float, event: TraversalEvent,
): TraversalEvent {
    moveTo(c, body, hold.feet(c.ledgeTuning), dt)
    return event
}

/** Plays the drop clip until the hands leave, then the body is dynamic, pushed off the wall. */
private fun TraversalStep.letGo(
    c: TraversalComponent, body: TraversalBody, hold: LedgeHold, dt: Float,
): TraversalEvent {
    val clip = clipOf(c, TraversalState.DROP.name, MoveClips.DROP)
    c.move = ClimbPlanner.drop(hold, clip, c.ledgeTuning, c.ledgeTuning.dropPush)
    c.state = TraversalState.DROP
    c.pose = ""
    c.time = 0f
    return stay(c, body, hold, dt, TraversalEvent.MOVING)
}

/** Until the hands leave the edge, a jump is still a jump back. */
internal fun TraversalStep.dropping(
    c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float,
): TraversalEvent {
    val jumps = input.jumpPressed && jumpBack(c, body, input, dt)
    return if (jumps) TraversalEvent.MOVING else following(c, body, input, dt)
}

private fun TraversalStep.climbUp(
    c: TraversalComponent, body: TraversalBody, hold: LedgeHold, input: TraversalInput, dt: Float,
): Boolean {
    val path = climbPath(c, hold, input)
    c.lastLedgeRefusal = if (path == null) LedgeRefusal.NO_ROOM else null
    c.refuse(TraversalState.CLIMB_UP, c.lastLedgeRefusal?.reason, input)
    if (path == null) return false
    c.path = path
    c.state = TraversalState.CLIMB_UP
    c.pose = ""
    c.time = 0f
    moveTo(c, body, hold.feet(c.ledgeTuning), dt)
    return true
}

private fun TraversalStep.shimmy(
    c: TraversalComponent, body: TraversalBody, strafe: Float, input: TraversalInput, dt: Float,
): TraversalEvent {
    val tuning = c.ledgeTuning
    val from = c.hold ?: return finish(c, body, null, null)
    if (abs(strafe) >= tuning.stickThreshold) {
        val way = along(c, body, strafe, input, dt)
        c.time = if (c.state == TraversalState.SHIMMY) c.time + way else 0f
        c.state = TraversalState.SHIMMY
        c.pose = if (strafe < 0f) TraversalComponent.SHIMMY_LEFT else ""
    } else {
        c.state = TraversalState.HANG
        c.pose = ""
    }
    val hold = c.hold ?: from
    brace(c, hold, input)
    return stay(c, body, hold, dt, TraversalEvent.MOVING)
}

/** Where there is wall under his feet he hangs with them on it, if the Animator has the clip. */
internal fun TraversalStep.brace(c: TraversalComponent, hold: LedgeHold, input: TraversalInput) {
    val braced = when (c.poseName) {
        TraversalState.HANG.name -> TraversalComponent.HANG_BRACED
        TraversalState.SHIMMY.name -> TraversalComponent.SHIMMY_BRACED
        TraversalComponent.SHIMMY_LEFT -> TraversalComponent.SHIMMY_BRACED_LEFT
        else -> return
    }
    val shown = clipFor(c, braced, loop = true) != null
    if (shown && hold.braced(c.ledgeTuning, probeOf(input))) c.pose = braced
}

/**
 * The lowest his feet may hang from an edge he catches in the air: on the floor under him, if there is one. Seen from
 * the feet he would hang doubled up under an edge he meets at the chest.
 */
internal fun TraversalStep.floorUnder(c: TraversalComponent, feet: Vector3f, input: TraversalInput): Float {
    val drop = c.ledgeTuning.hangDrop
    return ClimbPlanner.groundUnder(feet, drop, queries, input.layerMask, input.exclude)?.y ?: (feet.y - drop)
}
