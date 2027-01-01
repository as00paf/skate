package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import org.joml.Vector3f

internal fun TraversalStep.probeOf(input: TraversalInput) = Probe(queries, input.layerMask, input.exclude)

/** A pole ahead, monkey bars or a swing bar in reach, or a wall beside to run along; null when none is in reach. */
internal fun TraversalStep.caughtInAir(
    c: TraversalComponent,
    body: TraversalBody,
    input: TraversalInput,
): TraversalEvent? {
    val probe = probeOf(input)
    val feet = body.feet
    val pole = if (c.climb) {
        ClimbPlanner.find(feet, input.forward, c.climbTuning, queries, input.layerMask, input.exclude)
    } else {
        null
    }
    val bar = if (c.climb) OverheadPlanner.find(feet, input.forward, input.speed, c.overheadTuning, probe) else null
    val run = if (c.wallRun) SideWallRunPlanner.find(feet, input.forward, input.speed, c.sideWallRun, probe) else null
    return when {
        pole?.kind == ClimbKind.POLE && !c.justLeft(pole.obstacle) -> startClimb(c, body, pole, input)
        bar != null && !c.justLeft(bar.obstacle) -> startOverhead(c, body, bar)
        run != null && !c.justLeft(run.obstacle, run.face, run.normal) -> startSideRun(c, body, run)
        else -> null
    }
}

internal fun TraversalStep.startSideRun(c: TraversalComponent, body: TraversalBody, run: SideRun): TraversalEvent {
    c.sideRun = run
    val size = c.ledgeTuning
    run.body.set(size.bodyRadius, size.bodyHeight / 2f, size.bodyRadius)
    c.state = TraversalState.WALL_RUN_SIDE
    c.pose = if (run.leftSide) TraversalComponent.WALL_RUN_SIDE_LEFT else ""
    c.time = 0f
    body.kinematic = true
    body.face(run.yaw)
    return TraversalEvent.STARTED
}

internal fun TraversalStep.startOverhead(c: TraversalComponent, body: TraversalBody, hold: BarHold): TraversalEvent {
    c.barHold = hold
    c.state = if (hold.kind == ClimbKind.SWING) TraversalState.SWING else TraversalState.BARS
    c.pose = ""
    c.time = 0f
    body.kinematic = true
    body.face(hold.yaw)
    return TraversalEvent.STARTED
}

/** The stick moves the hands along the bars while the bars go on; crouch or jump lets go. */
internal fun TraversalStep.onBars(
    c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float,
): TraversalEvent {
    val hold = c.barHold ?: return finish(c, body, null, null)
    val t = c.overheadTuning
    val stick = Vector3f(input.move).setComponent(1, 0f)
    c.time += dt
    val moving = stick.length() >= c.ledgeTuning.stickThreshold
    val next = Vector3f(hold.hands).fma(t.barsSpeed * dt, if (moving) stick.normalize() else stick)
    val bar = if (moving) OverheadPlanner.barsAt(next, probeOf(input)) else null
    return when {
        input.dropPressed || input.jumpPressed -> {
            val pace = if (moving) t.barsSpeed else 0f
            finish(c, body, c.placedFeet, Vector3f(hold.along).mul(pace))
        }
        bar == null -> {
            moveTo(c, body, hold.feet(t.handReach), dt)
            TraversalEvent.MOVING
        }
        else -> {
            hold.hands.set(bar.point)
            hold.obstacle = bar.gameObject
            hold.along.set(stick)
            body.face(hold.yaw)
            moveTo(c, body, hold.feet(t.handReach), dt)
            TraversalEvent.MOVING
        }
    }
}

/** A pendulum about the bar: the stick along the swing pumps it, jump lets go with its speed, crouch drops. */
internal fun TraversalStep.swinging(
    c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float,
): TraversalEvent {
    val hold = c.barHold ?: return finish(c, body, null, null)
    val t = c.overheadTuning
    return when {
        input.jumpPressed -> finish(c, body, c.placedFeet, OverheadPlanner.release(hold, t))
        input.dropPressed -> finish(c, body, c.placedFeet, hold.swingVelocity(t.handReach))
        else -> {
            OverheadPlanner.swing(hold, input.move.dot(hold.along), t, dt)
            c.time += dt
            moveTo(c, body, hold.feet(t.handReach), dt)
            TraversalEvent.MOVING
        }
    }
}

/** Hanging from monkey bars, swinging from a bar or running along a wall. */
internal fun TraversalStep.airHold(c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float) =
    when (c.state) {
        TraversalState.BARS -> onBars(c, body, input, dt)
        TraversalState.SWING -> swinging(c, body, input, dt)
        else -> sideRunning(c, body, input, dt)
    }

/**
 * Along the wall until it ends, something is in the way, the run tires or jump kicks off it. Each step goes on from the
 * last place, as physics has moved a dynamic body on since: counting from the body would add its speed every frame.
 */
internal fun TraversalStep.sideRunning(
    c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float,
): TraversalEvent {
    val run = c.sideRun ?: return finish(c, body, null, null)
    c.time += dt
    val from = c.placedFeet ?: body.feet
    return when (val step = SideWallRunPlanner.advance(run, from, input, dt, probeOf(input))) {
        is SideWallRunPlanner.Step.End -> finish(c, body, step.feet, step.velocity)
        is SideWallRunPlanner.Step.Run -> {
            moveTo(c, body, step.feet, dt)
            TraversalEvent.MOVING
        }
    }
}
