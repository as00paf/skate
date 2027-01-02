package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import org.joml.Vector3f

/** The hang an edge is grabbed for: its [clip], and whether the hands turn as that has them. */
internal class CaughtHang(val clip: MoveClip, val turnsHands: Boolean)

/** The hips come to where the hang has them, or the arms would be too short as its clip fades in. */
internal fun TraversalComponent.hipsOntoEdge(): Vector3f? {
    val hang = catches?.clip ?: return null
    val share = MotionWarp.ease(time / (path?.duration ?: ledgeTuning.grabDurationSec))
    return Vector3f(hang.hipsStart).mul(share).rotateY(hold?.yaw ?: 0f)
}

internal fun TraversalStep.caughtIn(c: TraversalComponent, hold: LedgeHold, input: TraversalInput): CaughtHang? {
    val braced = clipFor(c, TraversalComponent.HANG_BRACED, loop = true)
        ?.takeIf { hold.braced(c.ledgeTuning, probeOf(input)) }
    return braced?.let { CaughtHang(it, turnsHands = true) }
        ?: clipFor(c, TraversalState.HANG.name, loop = true)?.let { CaughtHang(it, turnsHands = false) }
}
