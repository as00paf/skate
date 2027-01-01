package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.physics3d.PhysicsHit
import org.joml.Vector3f

/**
 * [hold] moved sideways to where both hands have the face in front of them, or to the middle of one that is narrower:
 * found at the face's very edge, the hands would reach past it and the climb would never start.
 */
internal fun ontoFace(hold: ClimbHold, tuning: ClimbTuning, probe: Probe): ClimbHold {
    val from = Vector3f(hold.feet).add(0f, tuning.climbProbeHeight, 0f)
    val reach = tuning.wallGap + DEPTH
    fun faceAt(side: Float): PhysicsHit? {
        val at = Vector3f(from).fma(side, hold.right)
        return probe.ray(at, Vector3f(at).fma(-reach, hold.normal))
            ?.takeIf { ClimbPlanner.climbableOf(it.gameObject)?.kind == hold.kind }
    }

    val side = sideOnFace(tuning.handSpread) { faceAt(it) != null }
    val face = if (side == 0f) null else faceAt(side)
    return face?.let {
        val normal = Vector3f(it.normal).setComponent(1, 0f).normalize()
        val feet = Vector3f(it.point).fma(tuning.wallGap, normal).setComponent(1, hold.feet.y)
        ClimbHold(hold.kind, normal, feet, it.gameObject)
    } ?: hold
}

/** Metres to the side from which the face is there [spread] to the left and to the right, as far as it is that wide. */
private fun sideOnFace(spread: Float, onFace: (Float) -> Boolean): Float {
    val seed = listOf(0, 1, -1).firstOrNull { onFace(it * STEP) } ?: return 0f
    fun last(towards: Int): Float {
        var steps = 0
        while (steps * STEP < 2f * spread && onFace((seed + (steps + 1) * towards) * STEP)) steps++
        return (seed + steps * towards) * STEP
    }
    val low = last(-1)
    val high = last(1)
    return if (high - low < 2f * spread) (low + high) / 2f else 0f.coerceIn(low + spread, high - spread)
}

/** Metres. */
private const val STEP = 0.05f

/** Metres behind the face where it still counts: a ray at its edge may have found it slanted. */
private const val DEPTH = 0.15f
