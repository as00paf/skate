package com.pafoid.skate.engine.gameplay.navigation

import org.joml.Vector3f
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** An agent as avoidance sees it: where it is and how it moves on X/Z. */
data class AvoidanceAgent(
    val position: Vector3f,
    val velocity: Vector3f,
    val radius: Float,
    /** Higher goes first: an agent gives way fully to a higher one, and shares the avoidance with an equal one. */
    val priority: Int = 0,
)

/**
 * Velocity-obstacle sampling on X/Z: picks the velocity nearest the preferred one that no neighbour will touch within
 * [Avoidance.choose]'s horizon. Against an equal neighbour each side takes half the turn (reciprocal velocity obstacles,
 * so the two do not both swerve the same way and oscillate); a higher-priority neighbour is avoided as it moves; a
 * lower one is ignored, as it gives way. When penalties tie, the candidate on the right of the preferred heading wins,
 * so two agents meeting head-on pass each other on the right.
 */
object Avoidance {

    /**
     * The velocity for [self], wanting [preferred] (its length is the agent's speed), among [speeds] (shares of
     * [maxSpeed]) in [DIRECTIONS] directions plus standing still; candidates [allowed] rejects (off the floor) are
     * skipped. Written into [dest].
     */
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
        fun consider(x: Float, z: Float) {
            candidate.set(x, 0f, z)
            if (candidate.lengthSquared() > 0f && !allowed(candidate)) return
            var penalty = candidate.distance(pref)
            for (n in relevant) {
                val t = timeToCollision(self, candidate, n)
                if (t < horizon) penalty += COLLISION_WEIGHT * maxSpeed * (1f / t.coerceAtLeast(MIN_TIME) - 1f / horizon)
            }
            val side = pref.x * candidate.z - pref.z * candidate.x
            // Right of the heading (Y up, +Z ahead: -X is right) wins ties, the same for every agent.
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
        consider(0f, 0f)
        return dest
    }

    /**
     * Seconds until [self], moving at [velocity], touches [other] (their radii plus [CONTACT_MARGIN]); infinite when
     * never. Against an equal-priority neighbour the relative velocity is the reciprocal one (2v - v_self - v_other).
     * Already touching: 0 when [velocity] closes in further, else never.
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

/** Gap kept between two agents' bodies (m). */
const val CONTACT_MARGIN = 0.05f

/** Candidate directions around the circle. */
const val DIRECTIONS = 24

private val FULL_SPEED = floatArrayOf(1f)
private const val FULL_TURN = (2.0 * Math.PI).toFloat()
private const val COLLISION_WEIGHT = 1.5f
private const val MIN_TIME = 0.02f
private const val TIE_BREAK = 1e-3f
