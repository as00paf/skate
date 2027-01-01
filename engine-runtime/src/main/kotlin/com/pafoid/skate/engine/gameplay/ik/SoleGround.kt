package com.pafoid.skate.engine.gameplay.ik

import com.pafoid.skate.engine.gameplay.ground.GroundMath
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Quaternionf
import org.joml.Vector3f
import org.joml.Vector3fc
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2

/** What a [FootLift] needs to know of its character. World space, metres. */
internal class LiftSetting(
    val origin: Vector3f,
    val groundNormal: Vector3fc,
    val groundVelocity: Vector3fc,
    val config: LiftConfig,
    /** Metres the character itself is raised in the next seconds. */
    val rise: (seconds: Float) -> Float,
    val raycast: (from: Vector3f, to: Vector3f) -> PhysicsHit?,
)

internal class LiftConfig(
    val maxReach: Float,
    /** Radians. */
    val maxPitch: Float,
    /** m/s: a slower foot is planted. */
    val swingSpeed: Float,
)

/** The ground under one foot of a pose, looked up only while the foot is near it. World space. */
internal class SoleGround {
    private val sole = List(MOST_POINTS + MOST_EDGES) { SolePoint() }
    private val grounds = arrayOfNulls<PhysicsHit>(MOST_POINTS + MOST_EDGES)
    private val turned = Vector3f()
    private val side = Vector3f()
    private val turn = Quaternionf()

    /** Horizontal, from the heel to the toes. */
    val forward = Vector3f()

    /** Horizontal, to the character's side: a positive angle around it raises the toes. */
    val axis = Vector3f(1f, 0f, 0f)

    /** Points of the sole. */
    var count = 0
        private set

    /** Steps the foot stands across, as points after the [count] of the sole. */
    private var edges = 0

    val lowest: Float get() = (0 until count).minOf { sole[it].at.y }
    val tip: Vector3f get() = sole[count - 1].at
    val found: Boolean get() = grounds.any { it != null }

    /** [place] fills in the sole's points. */
    fun look(ankle: Vector3f, points: Int, setting: LiftSetting, place: (List<SolePoint>) -> Unit) {
        count = points
        edges = 0
        grounds.fill(null)
        place(sole)
        forward.set(tip).sub(sole[0].at).setComponent(1, 0f)
        if (forward.lengthSquared() > TINY) axis.set(forward.normalize()).cross(WORLD_UP) else forward.zero()
        val near = GAP + GAP_SLOPE * distance(ankle, setting.origin)
        if (lowest - planeY(setting.origin, setting.groundNormal, ankle) > near) return
        for (i in 0 until count) grounds[i] = under(sole[i].at, setting)
        for (i in 1 until count) findEdge(i - 1, i, setting)
    }

    fun under(p: Vector3f, setting: LiftSetting): PhysicsHit? {
        val out = distance(p, setting.origin)
        val top = setting.origin.y + setting.config.maxReach + out * STEEPEST
        val from = Vector3f(p.x, top, p.z)
        val to = Vector3f(p.x, minOf(p.y, setting.origin.y) - DEPTH, p.z)
        val hit = if (top > p.y) setting.raycast(from, to) else null
        return hit?.takeIf { it.normal.y > STEEPEST_NORMAL }?.takeIf {
            val slope = GroundMath.horizontalLength(it.normal.x, it.normal.z) / it.normal.y
            it.point.y - setting.origin.y <= setting.config.maxReach + out * minOf(slope, STEEPEST)
        }
    }

    /** How far the ground at [hit] stands above the surface under the toe tip; null without one. */
    fun aboveTip(hit: PhysicsHit): Float? =
        grounds[count - 1]?.let { hit.point.y - planeY(it.point, it.normal, hit.point) }

    /** Where the ground steps between two points, the shoe has to clear the upper tread up to its edge. */
    private fun findEdge(back: Int, front: Int, setting: LiftSetting) {
        val middle = Vector3f(sole[back].at).lerp(sole[front].at, 0.5f)
        val behind = surfaceY(grounds[back], middle)
        val before = surfaceY(grounds[front], middle)
        val upper = grounds[if (behind > before) back else front]
        if (upper == null || abs(behind - before) < LOWEST_STEP) return
        val high = Vector3f(sole[if (behind > before) back else front].at)
        val low = Vector3f(sole[if (behind > before) front else back].at)
        repeat(EDGE_ROUNDS) {
            middle.set(high).lerp(low, 0.5f)
            val hit = under(middle, setting)
            val onUpper = hit != null && abs(planeY(upper.point, upper.normal, hit.point) - hit.point.y) < LOWEST_STEP
            (if (onUpper) high else low).set(middle)
        }
        val at = count + edges++
        val turnedOut = abs(sole[back].side.dot(forward))
        sole[at].at.set(low).fma(if (behind > before) turnedOut else -turnedOut, forward)
        sole[at].side.set(sole[back].side)
        grounds[at] = upper
    }

    /**
     * How far the foot is inside the ground at its deepest when it turns by [angle] around the [ankle] and the
     * character has [sunk] by some metres; the ground is known no further than it was searched.
     */
    fun deepest(ankle: Vector3f, angle: Float, sunk: Float = 0f): Float =
        (0 until count + edges).maxOf { depth(it, ankle, angle) } + sunk.coerceIn(0f, DEPTH)

    /** The same at point [i], an edge of the shoe beside it included; negative above the ground. */
    fun depth(i: Int, ankle: Vector3f, angle: Float): Float {
        val ground = grounds[i] ?: return -DEPTH
        val p = turnedAt(i, ankle, angle)
        turn.transform(sole[i].side, side)
        val edge = abs(GroundMath.verticalOnSlope(side.x, side.z, ground.normal) - side.y)
        val slope = GroundMath.horizontalLength(ground.normal.x, ground.normal.z)
        return planeY(ground.point, ground.normal, p) - p.y + edge + slope * BULGE
    }

    /** Metres point [i] is in front of the [ankle]. */
    fun reach(i: Int, ankle: Vector3f, angle: Float): Float = turnedAt(i, ankle, angle).sub(ankle).dot(forward)

    private fun turnedAt(i: Int, ankle: Vector3f, angle: Float): Vector3f =
        turn.rotationAxis(angle, axis.x, axis.y, axis.z).transform(turned.set(sole[i].at).sub(ankle)).add(ankle)

    /** Radians the sole rises toward the toes. */
    fun soleSlope(): Float {
        val ball = Vector3f(sole[1].at).sub(sole[0].at)
        return atan2(ball.y, ball.dot(forward))
    }

    /** Radians the ground at point [i] rises toward the toes. */
    fun slopeAt(i: Int): Float =
        grounds[i]?.let { atan(GroundMath.verticalOnSlope(forward.x, forward.z, it.normal)) } ?: 0f

    private companion object {
        const val MOST_POINTS = 3
        const val MOST_EDGES = MOST_POINTS - 1
        const val EDGE_ROUNDS = 2
        const val TINY = 1e-3f

        /** Metres above the ground plane where a foot still matters; it grows per metre from the body. */
        const val GAP = 0.2f
        const val GAP_SLOPE = 0.5f

        /** Rise per metre of the steepest ground that counts. */
        const val STEEPEST = 1.2f

        /** A steeper face is the side of something: extended to the shoe it would be far too high. */
        const val STEEPEST_NORMAL = 0.5f

        /** Metres the shoe is rounder than its points, on ground it does not lie flat on. */
        const val BULGE = 0.04f
    }
}

/** Metres. */
internal const val LOWEST_STEP = 0.03f

/** Metres below the sole that are searched, so a pitched foot finds the ground under its heel. */
private const val DEPTH = 0.15f

private fun surfaceY(ground: PhysicsHit?, at: Vector3f): Float =
    ground?.let { planeY(it.point, it.normal, at) } ?: (at.y - DEPTH)

private fun distance(a: Vector3f, b: Vector3f): Float = GroundMath.horizontalLength(a.x - b.x, a.z - b.z)

/** The height at [at] of the plane through [on]. */
private fun planeY(on: Vector3f, normal: Vector3fc, at: Vector3f): Float =
    on.y + GroundMath.verticalOnSlope(at.x - on.x, at.z - on.z, Vector3f(normal))
