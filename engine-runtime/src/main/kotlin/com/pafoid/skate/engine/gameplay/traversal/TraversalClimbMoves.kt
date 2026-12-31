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

/** A ladder or pole climbed down goes back through its up clip. */
internal fun climbsBackward(hold: ClimbHold, rise: Float): Boolean = rise < 0f && hold.kind != ClimbKind.WALL

/** Metres the hands and feet go up in one round. */
internal fun TraversalStep.poleCycle(c: TraversalComponent): Float =
    upClip(c, ClimbKind.POLE).travel.y.takeIf { it > MIN_CYCLE } ?: MoveClips.POLE.travel.y

private const val MIN_CYCLE = 0.05f

private fun TraversalStep.upClip(c: TraversalComponent, kind: ClimbKind) = when (kind) {
    ClimbKind.LADDER -> clipOf(c, TraversalState.LADDER.name, MoveClips.LADDER)
    ClimbKind.POLE -> clipOf(c, TraversalState.POLE.name, MoveClips.POLE)
    else -> clipOf(c, TraversalState.WALL_CLIMB.name, MoveClips.WALL_UP)
}
