package com.pafoid.skate.engine.gameplay.ground

import org.joml.Vector3f
import kotlin.math.abs

/** An upright face [distance] metres ahead of the feet, whose top is [height] above them. */
data class StepAhead(val height: Float, val distance: Float)

/** Finds the edges of the steps around a point on the ground, along the unit direction ahead. */
class StepScan(private val config: GroundConfig, private val highest: Float, private val caster: RayCaster) {

    /** The steps up from [ground] towards [ahead], the first within [reach] metres and the others a tread apart. */
    fun up(ground: Vector3f, ahead: Vector3f, reach: Float, most: Int): List<StepNose> =
        chain(ground, ahead, reach, most) { from, far ->
            GroundDetector(config.copy(stepProbeDistance = far), caster).findStep(from, ahead.x, ahead.z)
                ?.takeIf { it.height <= highest + SLACK }
        }

    /** The steps down, as [up]; [StepNose.high] is the ground before the edge. */
    fun down(ground: Vector3f, ahead: Vector3f, reach: Float, most: Int): List<StepNose> =
        chain(ground, ahead, reach, most) { from, far ->
            edge(from, ahead, far)?.let { d -> dropAt(from, ahead, d)?.let { StepAhead(-it, d) } }
        }.map { StepNose(it.at, it.high, it.low) }

    /** Metres to an upright edge where the ground ends within [reach]; null on level ground and on a slope. */
    fun edge(ground: Vector3f, ahead: Vector3f, reach: Float): Float? {
        val far = Vector3f(ground).fma(reach, ahead)
        val level = caster.cast(Vector3f(far).add(0f, SHALLOW, 0f), Vector3f(far).sub(0f, SHALLOW, 0f)) != null
        val face = if (level) null else faceBelow(ground, ahead, reach, SHALLOW)
        return face?.takeIf { near -> faceBelow(ground, ahead, reach, DEEP)?.let { abs(it - near) <= LEAN } ?: false }
    }

    private fun faceBelow(ground: Vector3f, ahead: Vector3f, reach: Float, depth: Float): Float? {
        val far = Vector3f(ground).fma(reach, ahead).sub(0f, depth, 0f)
        val length = reach + SLACK
        return caster.cast(far, Vector3f(far).fma(-length, ahead))?.takeIf { it > 0f }?.let { reach - it * length }
    }

    private fun dropAt(ground: Vector3f, ahead: Vector3f, distance: Float): Float? {
        val from = Vector3f(ground).fma(distance + PAST, ahead)
        val deepest = highest + SLACK
        return caster.cast(from, Vector3f(from).sub(0f, deepest, 0f))?.let { it * deepest }
    }

    private inline fun chain(
        ground: Vector3f, ahead: Vector3f, reach: Float, most: Int, next: (Vector3f, Float) -> StepAhead?,
    ): List<StepNose> {
        val found = ArrayList<StepNose>()
        val from = Vector3f(ground)
        var at = 0f
        while (found.size < most) {
            val step = next(from, if (found.isEmpty()) reach else StepPath.MAX_TREAD) ?: break
            at += step.distance
            found += StepNose(at, from.y, from.y + step.height)
            from.fma(step.distance, ahead).add(0f, step.height, 0f)
        }
        return found
    }

    private companion object {
        /** Metres below the ground where a face is looked for, twice to tell it from a slope. */
        const val SHALLOW = 0.05f
        const val DEEP = 0.08f

        /** Metres the two may differ on a face of 65 degrees. */
        const val LEAN = 0.014f
        const val SLACK = 0.02f

        /** Metres past an edge, so a ray down does not graze it: Bullet's hit a box 2 cm early. */
        const val PAST = 0.05f
    }
}
