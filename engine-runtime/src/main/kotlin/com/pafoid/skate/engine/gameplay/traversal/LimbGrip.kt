package com.pafoid.skate.engine.gameplay.traversal

import org.joml.Vector3f

/** Where a clip has a hand or a foot, in the world, before IK. */
class LimbPlace(
    val at: Vector3f,
    /** The shoulder or the hip it hangs on. */
    val root: Vector3f = at,
    /** Metres: the length of the arm or leg. */
    val length: Float = Float.POSITIVE_INFINITY,
) {
    internal fun reaches(place: Vector3f): Boolean = root.distance(place) <= length + STRETCH

    private companion object {
        /** Metres a hand may be off the place it holds. */
        const val STRETCH = 0.01f
    }
}

/** One hand or foot on the wall. */
internal class LimbGrip(at: Vector3f) {
    /** Where it holds, or last held. */
    val place = Vector3f(at)

    var weight = 0f
        private set
    private var holds = false
    private val last = Vector3f(at)

    fun carry(carrier: HoldCarrier) {
        carrier.carry(place)
        carrier.carry(last)
    }

    /**
     * It lets go when the clip moves it on or it cannot reach its place any more, and takes the next one when it is
     * free. [onWall] is the wall point for a place, null when there is no wall.
     */
    fun update(limb: LimbPlace, dt: Float, onWall: (Vector3f) -> Vector3f?) {
        val moved = limb.at.distance(last)
        last.set(limb.at)
        if (holds) {
            holds = moved <= REACH_SPEED * dt && limb.at.distance(place) <= MAX_DRIFT && limb.reaches(place)
        } else if (moved <= STILL_SPEED * dt && weight == 0f) {
            onWall(limb.at)?.takeIf(limb::reaches)?.let {
                place.set(it)
                holds = true
            }
        }
        val step = dt / GRIP_SECONDS
        weight = (if (holds) weight + step else weight - step).coerceIn(0f, 1f)
    }

    /** On its way to the wall and back it goes straight between the clip's place and its own. */
    fun goal(name: String, limb: LimbPlace): TraversalGoal {
        val near = weight * weight * (3f - 2f * weight)
        return TraversalGoal(name, Vector3f(limb.at).lerp(place, near), (weight * 2f).coerceAtMost(1f))
    }

    private companion object {
        /** m/s: slower than this, a hand of the clip goes onto the wall. */
        const val STILL_SPEED = 0.6f

        /** m/s: faster than this, it reaches for the next hold; between the two it drifts, and keeps its place. */
        const val REACH_SPEED = 1.2f

        /** Metres from its place, the clip's gap to the wall included. */
        const val MAX_DRIFT = 0.35f
        const val GRIP_SECONDS = 0.15f
    }
}
