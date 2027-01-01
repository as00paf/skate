package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.physics3d.PhysicsHit
import org.joml.Vector3f

/**
 * The stick moves the hands along the bars, across a gap to the next ones, and at their end off onto a floor; over a
 * pit he holds on. Crouch or jump lets go.
 */
internal fun TraversalStep.onBars(
    c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float,
): TraversalEvent {
    val hold = c.barHold ?: return finish(c, body, null, null)
    val t = c.overheadTuning
    val moving = input.move.length() >= c.ledgeTuning.stickThreshold
    c.time += dt
    val exit = when {
        input.dropPressed || input.jumpPressed -> Vector3f(hold.along).mul(if (moving) t.barsSpeed else 0f)
        hold.gap != null -> acrossGap(hold, t, input, dt)
        moving -> alongBars(c, hold, input, dt)
        else -> null
    }
    return if (exit != null) {
        finish(c, body, c.placedFeet, exit)
    } else {
        body.face(hold.yaw)
        moveTo(c, body, hold.feet(t.handReach), dt)
        TraversalEvent.MOVING
    }
}

/** The speed he leaves the bars at; null while he holds on. */
private fun TraversalStep.alongBars(
    c: TraversalComponent, hold: BarHold, input: TraversalInput, dt: Float,
): Vector3f? {
    val t = c.overheadTuning
    val probe = probeOf(input)
    val way = Vector3f(input.move).setComponent(1, 0f).normalize()
    val step = t.barsSpeed * dt
    val bar = OverheadPlanner.barsAt(Vector3f(hold.hands).fma(step, way), probe)
    val across = if (bar == null) OverheadPlanner.barsAcross(hold.hands, way, t, probe) else null
    val next = bar ?: if (across == null) OverheadPlanner.alongSide(hold.hands, way, step, probe) else null
    if (across == null && next == null) return StepOffPlanner.offBars(hold, way, t, c.ledgeTuning, probe)
    hold.along.set(way)
    next?.let(hold::take)
    hold.gap = across?.let { BarGap(Vector3f(hold.hands), Vector3f(it.point)) }
    return acrossGap(hold, t, input, dt)
}

/** On to the next bars, whatever the stick does; the speed he falls at when they are gone. */
private fun TraversalStep.acrossGap(hold: BarHold, t: OverheadTuning, input: TraversalInput, dt: Float): Vector3f? {
    val gap = hold.gap
    gap?.let { hold.hands.set(it.advance(t.barsSpeed * dt)) }
    if (gap == null || gap.done < 1f) return null
    hold.gap = null
    val bar = OverheadPlanner.barsAt(hold.hands, probeOf(input))
    bar?.let(hold::take)
    return if (bar == null) Vector3f(hold.along).mul(t.barsSpeed) else null
}

private fun BarHold.take(bar: PhysicsHit) {
    hands.set(bar.point)
    obstacle = bar.gameObject
}
