package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import org.joml.Vector3f

internal fun TraversalStep.startSideRun(c: TraversalComponent, body: TraversalBody, run: SideRun): TraversalEvent {
    c.sideRun = run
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
    body.place(hold.feet(c.overheadTuning.handReach), Vector3f())
    return TraversalEvent.STARTED
}

/** The stick moves the hands along the bars while the bars go on; crouch or jump lets go. */
internal fun TraversalStep.onBars(c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float): TraversalEvent {
    val hold = c.barHold ?: return finish(c, body, null, null)
    val t = c.overheadTuning
    if (input.dropPressed || input.jumpPressed) return finish(c, body, hold.feet(t.handReach), Vector3f())
    val stick = Vector3f(input.move).setComponent(1, 0f)
    if (stick.length() < c.ledgeTuning.stickThreshold) {
        c.pose = ""
        body.place(hold.feet(t.handReach), Vector3f())
        return TraversalEvent.MOVING
    }
    val next = Vector3f(hold.hands).fma(t.barsSpeed * dt, stick.normalize())
    val bar = OverheadPlanner.barsAt(next, t, queries, input.layerMask, input.exclude)
    if (bar == null) {
        body.place(hold.feet(t.handReach), Vector3f())
        return TraversalEvent.MOVING
    }
    hold.hands.set(bar)
    hold.along.set(stick)
    body.face(hold.yaw)
    moveTo(body, hold.feet(t.handReach), dt)
    return TraversalEvent.MOVING
}

/** A pendulum about the bar: the stick along the swing pumps it, jump lets go with its speed, crouch drops. */
internal fun TraversalStep.swinging(c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float): TraversalEvent {
    val hold = c.barHold ?: return finish(c, body, null, null)
    val t = c.overheadTuning
    if (input.jumpPressed) return finish(c, body, hold.feet(t.handReach), OverheadPlanner.release(hold, t))
    if (input.dropPressed) return finish(c, body, hold.feet(t.handReach), hold.swingVelocity(t.handReach))
    OverheadPlanner.swing(hold, input.move.dot(hold.along), t, dt)
    c.time += dt
    moveTo(body, hold.feet(t.handReach), dt)
    return TraversalEvent.MOVING
}

internal fun TraversalStep.sideRunning(c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float): TraversalEvent {
    val run = c.sideRun ?: return finish(c, body, null, null)
    c.time += dt
    val step = SideWallRunPlanner.advance(
        run, body.feet, c.time, input.jumpPressed, input.dropPressed, c.sideWallRun, dt, queries, input.layerMask, input.exclude,
    )
    return when (step) {
        is SideWallRunPlanner.Step.End -> finish(c, body, step.feet, step.velocity)
        is SideWallRunPlanner.Step.Run -> {
            moveTo(body, step.feet, dt)
            TraversalEvent.MOVING
        }
    }
}
