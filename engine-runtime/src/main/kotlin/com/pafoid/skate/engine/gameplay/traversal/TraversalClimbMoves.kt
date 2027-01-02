package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import org.joml.Vector3f

/** A pole: jump leaps off, away and up. A wall or ladder: crouch lets go, pushed off. Null: still holding. */
internal fun letGo(c: TraversalComponent, hold: ClimbHold, input: TraversalInput): Vector3f? {
    val pole = hold.kind == ClimbKind.POLE
    val t = c.climbTuning
    return when {
        pole && input.jumpPressed -> Vector3f(hold.normal).mul(t.poleJumpSpeed).add(0f, t.poleJumpUp, 0f)
        !pole && input.dropPressed -> Vector3f(hold.normal).mul(c.ledgeTuning.dropPush)
        else -> null
    }
}

/**
 * This frame's climb: the up clip's rise sets the pace, a ladder or pole climbs down on its up clip backward, crouch
 * slides down a pole, in one held pose. Null when the stick holds still.
 */
internal fun TraversalStep.climbRise(c: TraversalComponent, hold: ClimbHold, input: TraversalInput, dt: Float): Float? {
    val push = -input.move.dot(hold.normal)
    val threshold = c.ledgeTuning.stickThreshold
    c.leaveAside(push, threshold)
    val up = upClip(c, hold.kind)
    val upRise = up.at(c.time + dt).y - up.at(c.time).y
    val backRise = up.at(c.time - dt).y - up.at(c.time).y
    val down = if (hold.kind == ClimbKind.WALL) {
        clipOf(c, TraversalComponent.WALL_CLIMB_DOWN, MoveClips.WALL_DOWN)
    } else {
        null
    }
    val pushDown = push <= -threshold
    val pose = when {
        hold.kind == ClimbKind.POLE && input.dropPressed -> TraversalComponent.POLE_SLIDE
        pushDown && down != null -> TraversalComponent.WALL_CLIMB_DOWN
        else -> ""
    }
    val rise = when {
        pose == TraversalComponent.POLE_SLIDE -> slideRise(c, hold, dt)
        push >= threshold -> upRise
        !pushDown -> null
        down != null -> down.at(c.time + dt).y - down.at(c.time).y
        else -> backRise
    }
    if (rise != null || hold.kind == ClimbKind.POLE) c.pose = pose
    return rise
}

private fun slideRise(c: TraversalComponent, hold: ClimbHold, dt: Float): Float =
    -c.climbTuning.poleSlideSpeed * (hold.pole?.slidePace(dt) ?: 1f) * dt

/** Metres the hands and feet go up in one round. */
internal fun TraversalStep.poleCycle(c: TraversalComponent): Float =
    upClip(c, ClimbKind.POLE).travel.y.takeIf { it > MIN_CYCLE } ?: MoveClips.POLE.travel.y

private const val MIN_CYCLE = 0.05f

/** Metres. */
private const val GROUND_REACH = 0.05f

/** Radians a second: he turns to a wall that turns. */
private const val SIDE_TURN = 2f

private fun TraversalStep.upClip(c: TraversalComponent, kind: ClimbKind) = when (kind) {
    ClimbKind.LADDER -> clipOf(c, TraversalState.LADDER.name, MoveClips.LADDER)
    ClimbKind.POLE -> clipOf(c, TraversalState.POLE.name, MoveClips.POLE)
    else -> clipOf(c, TraversalState.WALL_CLIMB.name, MoveClips.WALL_UP)
}

/**
 * The up clip's rise sets the pace; a ladder climbs down on its up clip backward. Reaching the ground ends the
 * climb. With the stick sideways he goes along a wall. Where the wall ends under the hands it goes onto the top if
 * there is room to stand; a pole's top has none, and there he steps onto a deck in front of it.
 */
internal fun TraversalStep.onWall(
    c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float,
): TraversalEvent {
    val hold = c.climbHold
    val off = hold?.let { letGo(c, it, input) }
    hold?.let { it.time += dt }
    return when {
        hold == null -> finish(c, body, null, null)
        hold.kind != ClimbKind.POLE && input.jumpPressed && hold.time > c.jumpBack.grace ->
            if (jumpBack(c, body, input, dt)) {
                TraversalEvent.MOVING
            } else {
                holdStill(c, body, hold, dt)
                TraversalEvent.REFUSED
            }
        off != null -> finish(c, body, c.placedFeet, off)
        else -> climbOn(c, body, hold, input, dt)
    }
}

private fun TraversalStep.climbOn(
    c: TraversalComponent, body: TraversalBody, hold: ClimbHold, input: TraversalInput, dt: Float,
): TraversalEvent {
    val t = c.climbTuning
    hold.stray.zero()
    val aside = climbAside(c, hold, input, dt)
    val rise = aside?.y ?: climbRise(c, hold, input, dt)
    val next = hold.up(rise ?: 0f)
    if (aside != null) next.fma(aside.x, hold.right)
    val ground = if (rise != null && rise < 0f) groundBelow(hold, next, input) else null
    when {
        ground != null -> return finish(c, body, Vector3f(hold.feet.x, ground, hold.feet.z), Vector3f())
        rise == null -> holdStill(c, body, hold, dt)
        rise >= 0f && !ClimbPlanner.wallAt(hold, next, t.handHeight, t, queries, input.layerMask, input.exclude) -> {
            if (!offTop(c, body, hold, next, input, dt)) holdStill(c, body, hold, dt)
        }
        else -> {
            passTime(c, hold, rise, dt)
            hold.feet.set(if (aside == null) next else SideWall(hold, t, probeOf(input)).along(next, SIDE_TURN * dt))
            moveTo(c, body, hold.feet, dt)
            if (aside != null) body.face(hold.yaw)
        }
    }
    return TraversalEvent.MOVING
}

/** The height of the ground he reaches on the way down to [next]. */
private fun TraversalStep.groundBelow(hold: ClimbHold, next: Vector3f, input: TraversalInput): Float? {
    val below = hold.feet.y - next.y + GROUND_REACH
    return ClimbPlanner.groundUnder(hold.feet, below, queries, input.layerMask, input.exclude)?.y
        ?.takeIf { it >= next.y - GROUND_REACH }
}

private fun TraversalStep.holdStill(c: TraversalComponent, body: TraversalBody, hold: ClimbHold, dt: Float) {
    hold.pole?.advance(0f, sliding = false, dt)
    moveTo(c, body, hold.feet, dt)
}

/** Onto the wall's top as a CLIMB_UP; false when there is none, or no room to stand. */
@Suppress("LongParameterList")
internal fun TraversalStep.overTop(
    c: TraversalComponent, body: TraversalBody, hold: ClimbHold, next: Vector3f, input: TraversalInput, dt: Float,
): Boolean {
    val edge = ClimbPlanner.topEdge(hold, next, c.climbTuning, queries, input.layerMask, input.exclude) ?: return false
    val ledge = ClimbPlanner.holdAtTop(hold, edge, next, queries, input.layerMask, input.exclude)
    val path = climbPath(c, ledge, input)
    c.lastLedgeRefusal = if (path == null) LedgeRefusal.NO_ROOM else null
    c.refuse(TraversalState.CLIMB_UP, c.lastLedgeRefusal?.reason, input)
    if (path != null) {
        hold.feet.set(next)
        moveTo(c, body, next, dt)
        c.hold = ledge
        c.path = path.startingAt(next, TraversalStep.CLIMB_JOIN, bodyToo = true)
        c.climbHold = null
        c.state = TraversalState.CLIMB_UP
        c.pose = ""
        c.time = 0f
    }
    return path != null
}
