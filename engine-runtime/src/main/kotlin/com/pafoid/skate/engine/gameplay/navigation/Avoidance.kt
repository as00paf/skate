package com.pafoid.skate.engine.gameplay.navigation

import org.joml.Vector3f
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

data class AvoidanceAgent(
    val position: Vector3f,
    val velocity: Vector3f,
    val radius: Float,
    /** An agent gives way fully to a higher one, and shares the avoidance with an equal one. */
    val priority: Int = 0,
    /** Rather sidesteps a standing neighbour than stops behind it. */
    val goRound: Boolean = false,
) {
    val standing: Boolean get() = velocity.lengthSquared() < STANDING_SPEED * STANDING_SPEED
}

/**
 * Velocity-obstacle sampling on X/Z. Against an equal neighbour each side takes half the turn (reciprocal, so the two
 * do not swerve the same way and oscillate). Ties go to the right of the preferred heading, so agents meeting head-on
 * pass on the right. With Y up and +Z ahead, right is -X.
 */
object Avoidance {

    /** [preferred]'s length is the agent's speed. Candidates [allowed] rejects (off the floor) are skipped. */
    fun choose(
        self: AvoidanceAgent,
        preferred: Vector3f,
        maxSpeed: Float,
        neighbors: List<AvoidanceAgent>,
        horizon: Float,
        speeds: FloatArray = FULL_SPEED,
        allowed: (Vector3f) -> Boolean = { true },
        dest: Vector3f = Vector3f(),
    ): Vector3f {
        val pref = Vector3f(preferred.x, 0f, preferred.z)
        if (pref.length() > maxSpeed) pref.normalize(maxSpeed)
        val relevant = neighbors.filter { it.priority >= self.priority && it !== self }
        val candidate = Vector3f()
        var best = Float.POSITIVE_INFINITY
        dest.zero()
        fun consider(x: Float, z: Float, cost: Float = 0f) {
            candidate.set(x, 0f, z)
            if (candidate.lengthSquared() > 0f && !allowed(candidate)) return
            var penalty = cost + candidate.distance(pref)
            for (n in relevant) {
                val t = timeToCollision(self, candidate, n)
                if (t < horizon) penalty += COLLISION_WEIGHT * maxSpeed * (1f / t.coerceAtLeast(MIN_TIME) - 1f / horizon)
            }
            val side = pref.x * candidate.z - pref.z * candidate.x
            if (side < 0f) penalty += TIE_BREAK
            if (penalty < best) {
                best = penalty
                dest.set(candidate)
            }
        }
        consider(pref.x, pref.z)
        val baseAngle = if (pref.lengthSquared() > 0f) atan2(pref.z, pref.x) else 0f
        for (share in speeds) {
            val speed = share * maxSpeed
            for (i in 0 until DIRECTIONS) {
                val a = baseAngle + i * FULL_TURN / DIRECTIONS
                consider(cos(a) * speed, sin(a) * speed)
            }
        }
        val waitCost = if (waitsForever(self, pref, relevant, horizon)) WAIT_WEIGHT * maxSpeed else 0f
        consider(0f, 0f, waitCost)
        return dest
    }

    private fun waitsForever(
        self: AvoidanceAgent,
        preferred: Vector3f,
        neighbors: List<AvoidanceAgent>,
        horizon: Float,
    ): Boolean = self.goRound && neighbors.any { it.standing && timeToCollision(self, preferred, it) < horizon }

    /** Whether an agent of [radius] finds a free place [distance] from [goal] among the [standing] ones. */
    fun hasRoom(goal: Vector3f, distance: Float, radius: Float, standing: List<AvoidanceAgent>): Boolean {
        val near = standing.filter { it.position.distance(goal) < distance + radius + it.radius }
        return near.isEmpty() || (0 until DIRECTIONS).any { i ->
            val a = i * FULL_TURN / DIRECTIONS
            val x = goal.x + cos(a) * distance
            val z = goal.z + sin(a) * distance
            near.none { hypot(it.position.x - x, it.position.z - z) < it.radius + radius }
        }
    }

    /**
     * Infinite when never. Against an equal-priority neighbour the relative velocity is the reciprocal one
     * (2v - v_self - v_other). Already touching: 0 when [velocity] closes in further, else never.
     */
    fun timeToCollision(self: AvoidanceAgent, velocity: Vector3f, other: AvoidanceAgent): Float {
        val px = other.position.x - self.position.x
        val pz = other.position.z - self.position.z
        val reciprocal = other.priority == self.priority
        val wx = (if (reciprocal) 2f * velocity.x - self.velocity.x else velocity.x) - other.velocity.x
        val wz = (if (reciprocal) 2f * velocity.z - self.velocity.z else velocity.z) - other.velocity.z
        val r = self.radius + other.radius + CONTACT_MARGIN
        val c = px * px + pz * pz - r * r
        val b = px * wx + pz * wz
        if (c < 0f) return if (b > 0f) 0f else Float.POSITIVE_INFINITY
        val a = wx * wx + wz * wz
        if (a <= 0f || b <= 0f) return Float.POSITIVE_INFINITY
        val disc = b * b - a * c
        if (disc <= 0f) return Float.POSITIVE_INFINITY
        return (b - sqrt(disc)) / a
    }
}

/** Metres. */
const val CONTACT_MARGIN = 0.05f

const val DIRECTIONS = 24

private val FULL_SPEED = floatArrayOf(1f)
private const val FULL_TURN = (2.0 * Math.PI).toFloat()
private const val COLLISION_WEIGHT = 1.5f

/** Makes stopping cost more than a turn of a right angle and one step of [DIRECTIONS], and less than turning back. */
private const val WAIT_WEIGHT = 0.6f
private const val STANDING_SPEED = 0.05f
private const val MIN_TIME = 0.02f
private const val TIE_BREAK = 1e-3f
