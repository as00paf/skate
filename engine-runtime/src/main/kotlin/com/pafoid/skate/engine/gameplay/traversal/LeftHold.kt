package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.components.TraversalComponent
import org.joml.Vector3f
import kotlin.math.abs

/** What he let go of last: it is not caught again at once, nor is anything flush with it. */
class LeftHold(private val obstacle: Any?, private val point: Vector3f?, private val normal: Vector3f?) {

    fun isPartOf(obstacle: Any?, point: Vector3f?, normal: Vector3f?): Boolean =
        obstacle === this.obstacle || flush(point, normal)

    private fun flush(point: Vector3f?, normal: Vector3f?): Boolean {
        val face = this.normal?.takeIf { normal != null && normal.dot(it) > SAME_WAY }
        val between = this.point?.let { at -> point?.let { Vector3f(it).sub(at) } }
        return face != null && between != null && abs(between.dot(face)) < FLUSH
    }

    private companion object {
        const val SAME_WAY = 0.9f

        /** Metres. */
        const val FLUSH = 0.4f
    }
}

/** Remembers what the move is played on as he leaves it. */
internal fun TraversalComponent.lettingGo() {
    val climb = climbHold
    val run = sideRun
    left = when {
        hold != null -> hold?.let { LeftHold(it.obstacle, it.point(), it.normal) }
        climb != null -> LeftHold(climb.obstacle, climb.face(climbTuning.wallGap), climb.normal)
        run != null -> LeftHold(run.obstacle, run.face, run.normal)
        else -> LeftHold(obstacle, null, null)
    }
    regrabIn = regrabDelay
}

/** Whether it is too early to catch [obstacle] again, which he may have just let go of. */
internal fun TraversalComponent.justLeft(obstacle: Any?, point: Vector3f? = null, normal: Vector3f? = null): Boolean =
    regrabIn > 0f && left?.isPartOf(obstacle, point, normal) != false

/** The wall [gap] metres in front of his feet. */
internal fun ClimbHold.face(gap: Float): Vector3f = Vector3f(feet).fma(-gap, normal)

/**
 * The stick still points at the wall he jumped back from: until he lets go of it, turns it or stands, it does nothing.
 * It would pull him back to that wall, or off the ledge he catches.
 */
internal fun TraversalComponent.withoutHeldStick(input: TraversalInput): TraversalInput {
    val held = heldStick ?: return input
    val length = input.move.length()
    val stands = !active && input.grounded
    if (stands || length < ledgeTuning.stickThreshold || input.move.dot(held) < STICK_TURNED * length) heldStick = null
    return if (heldStick == null) input else input.copy(move = Vector3f())
}

/** [input] without what he held as he got down, until he lets go of it. */
internal fun TraversalComponent.withoutHeldKeys(input: TraversalInput): TraversalInput {
    val without = heldKeys?.without(input, ledgeTuning.stickThreshold)
    if (without == null) heldKeys = null
    return without ?: input
}

/** Cosine of 60 degrees. */
private const val STICK_TURNED = 0.5f
