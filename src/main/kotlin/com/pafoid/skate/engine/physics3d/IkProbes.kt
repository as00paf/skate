package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.GameObject
import org.joml.Matrix3f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.cos

/** What [IkProbes.groundNormal] found under a point: where the ground is and which way it faces. */
data class GroundContact(
    val point: Vector3f,
    val normal: Vector3f,
    /** How far the ground is below the probed point along up (negative when the ground is above it). */
    val depth: Float,
    val gameObject: GameObject?,
)

/** A ledge or wall-top edge found by [IkProbes.findLedge]: a hand or foot target for climbing, vaults and boneless. */
data class LedgeEdge(
    /** The point on the edge in front of the character, at the top surface's height. */
    val point: Vector3f,
    /** The wall face's normal, pointing back at the character. */
    val wallNormal: Vector3f,
    /** The top surface's normal. */
    val topNormal: Vector3f,
    /** Unit direction along the edge (up × [wallNormal]). */
    val along: Vector3f,
    /** Height of the edge above the probe origin, along up. */
    val height: Float,
    val gameObject: GameObject?,
)

/** Where a hand lands, from [IkProbes.handPlant]. */
data class HandPlant(
    /** The contact point on the surface. */
    val point: Vector3f,
    /** The centre of the swept sphere at contact: where the palm sits, one radius off the surface. */
    val palm: Vector3f,
    val normal: Vector3f,
    /** Distance travelled from the start of the sweep. */
    val distance: Float,
    val gameObject: GameObject?,
)

/** Where [IkProbes.findLedge] looks, relative to the probe origin (usually the feet). Lengths in metres. */
data class LedgeSearch(
    /** How far in front of the origin an edge may be. */
    val reach: Float = 1f,
    /** Lowest edge height above the origin (below it is a step, for the ground probe). */
    val minHeight: Float = 0.5f,
    /** Highest edge height above the origin. */
    val maxHeight: Float = 2.2f,
    /** Width of the searched volume across the forward direction. */
    val width: Float = 0.6f,
    /** Spacing of the downward rays that look for the top surface. */
    val step: Float = 0.1f,
    /** Free space a hand needs above the edge; 0 skips the check. */
    val clearance: Float = 0.25f,
    /** Steepest top surface that still counts as a ledge, in degrees from up. */
    val maxTopSlopeDegrees: Float = 35f,
) {
    init {
        require(reach > 0f && step > 0f && width > 0f) { "reach, step and width must be positive" }
        require(maxHeight > minHeight) { "maxHeight must be above minHeight" }
    }
}

/**
 * World probes for IK targets (ANI-28 §6 slice g): the ground under a foot and its normal, the nearest ledge edge in
 * front of a character, and where a reaching hand lands. They only read the scene through [ScenePhysicsQueries], so
 * they work on every backend and on a fake in tests. A probe that finds nothing returns null: the caller sets that
 * goal's weight to 0, or keeps the last good target for a few frames with [ProbeHold].
 *
 * Every probe takes a layer mask and a body to skip (usually the character's own).
 */
class IkProbes(private val queries: ScenePhysicsQueries) {
    constructor(world: IPhysics3D) : this(ScenePhysicsQueries.of(world))

    /**
     * The ground under [point]: a ray from [above] metres over it to [below] metres under it, along [up]. Null when
     * nothing is hit or the ground is steeper than [maxSlopeDegrees].
     */
    fun groundNormal(
        point: Vector3f,
        up: Vector3f = UP,
        above: Float = 0.5f,
        below: Float = 1.5f,
        maxSlopeDegrees: Float = 90f,
        layerMask: Int = ALL_LAYERS,
        exclude: IPhysicsBody3D? = null,
    ): GroundContact? {
        val u = Vector3f(up).normalize()
        val from = Vector3f(u).mul(above).add(point)
        val to = Vector3f(u).mul(-below).add(point)
        val hit = queries.raycast(from, to, layerMask, exclude) ?: return null
        val normal = Vector3f(hit.normal).normalize()
        if (normal.dot(u) < cos(Math.toRadians(maxSlopeDegrees.toDouble())).toFloat() - EPSILON) return null
        return GroundContact(Vector3f(hit.point), normal, Vector3f(point).sub(hit.point).dot(u), hit.gameObject)
    }

    /**
     * The nearest ledge edge in front of [origin] along [forward] (flattened against [up]), between
     * [LedgeSearch.minHeight] and [LedgeSearch.maxHeight] above it and within [LedgeSearch.reach].
     *
     * An overlap of the searched volume skips the rays when nothing is there. Downward rays stepping forward find the
     * top surface, a forward ray just under it finds the wall face, and the edge is where they meet. An overlap above
     * the edge rejects ledges with no room for a hand.
     */
    fun findLedge(
        origin: Vector3f,
        forward: Vector3f,
        up: Vector3f = UP,
        search: LedgeSearch = LedgeSearch(),
        layerMask: Int = ALL_LAYERS,
        exclude: IPhysicsBody3D? = null,
    ): LedgeEdge? {
        val u = Vector3f(up).normalize()
        val f = Vector3f(forward).sub(Vector3f(u).mul(forward.dot(u)))
        if (f.lengthSquared() < EPSILON) return null
        f.normalize()
        val side = Vector3f(u).cross(f)
        val rotation = Matrix3f(side, u, f).getNormalizedRotation(Quaternionf())

        val midHeight = (search.minHeight + search.maxHeight) / 2f
        val volume = ColliderShape.Box(Vector3f(search.width / 2f, (search.maxHeight - search.minHeight) / 2f, search.reach / 2f))
        val centre = Vector3f(origin).fma(search.reach / 2f, f).fma(midHeight, u)
        if (queries.overlap(volume, centre, rotation, layerMask, exclude).isEmpty()) return null

        val top = topSurface(origin, f, u, search, layerMask, exclude) ?: return null
        val topHeight = Vector3f(top.point).sub(origin).dot(u)

        // The wall face, just under the top: a forward ray from the character
        val wallFrom = Vector3f(origin).fma(topHeight - WALL_DROP, u)
        val wallTo = Vector3f(wallFrom).fma(search.reach + search.step, f)
        val wall = queries.raycast(wallFrom, wallTo, layerMask, exclude) ?: return null
        val wallNormal = Vector3f(wall.normal).normalize()
        if (abs(wallNormal.dot(u)) > MAX_WALL_TILT || wallNormal.dot(f) >= 0f) return null

        val edge = Vector3f(wall.point).fma(Vector3f(top.point).sub(wall.point).dot(u), u)
        if (search.clearance > 0f && !roomAbove(edge, wallNormal, u, rotation, search.clearance, top.gameObject, layerMask, exclude)) return null
        val along = Vector3f(u).cross(wallNormal).normalize()
        return LedgeEdge(edge, wallNormal, Vector3f(top.normal).normalize(), along, topHeight, top.gameObject)
    }

    /**
     * Where a hand of [radius] reaching from [from] along [direction] lands within [reach]: a sphere sweep, so it
     * finds walls, ground and rails the hand would touch rather than what a thin ray would. Null when nothing is in reach.
     */
    fun handPlant(
        from: Vector3f,
        direction: Vector3f,
        reach: Float,
        radius: Float = DEFAULT_HAND_RADIUS,
        layerMask: Int = ALL_LAYERS,
        exclude: IPhysicsBody3D? = null,
    ): HandPlant? {
        if (direction.lengthSquared() < EPSILON || reach <= 0f) return null
        val d = Vector3f(direction).normalize()
        val to = Vector3f(from).fma(reach, d)
        val hit = queries.shapeCast(sphere(radius), from, to, layerMask, exclude) ?: return null
        val normal = Vector3f(hit.normal).normalize()
        val palm = Vector3f(hit.point)
        return HandPlant(Vector3f(palm).fma(-radius, normal), palm, normal, reach * hit.fraction, hit.gameObject)
    }

    /** First top surface along the forward scan, flat enough to stand a hand on. */
    private fun topSurface(origin: Vector3f, f: Vector3f, u: Vector3f, search: LedgeSearch, layerMask: Int, exclude: IPhysicsBody3D?): PhysicsHit? {
        val minDot = cos(Math.toRadians(search.maxTopSlopeDegrees.toDouble())).toFloat()
        var d = search.step
        while (d <= search.reach + EPSILON) {
            val from = Vector3f(origin).fma(d, f).fma(search.maxHeight + TOP_START, u)
            val to = Vector3f(origin).fma(d, f).fma(search.minHeight, u)
            val hit = queries.raycast(from, to, layerMask, exclude)
            // A hit at the very start is inside something taller than the search: not a ledge
            if (hit != null && hit.fraction > 0f && Vector3f(hit.normal).normalize().dot(u) >= minDot - EPSILON) return hit
            d += search.step
        }
        return null
    }

    /** True when a hand-sized box over the edge, on the top surface, touches nothing but the ledge itself. */
    private fun roomAbove(
        edge: Vector3f, wallNormal: Vector3f, u: Vector3f, rotation: Quaternionf, clearance: Float,
        ledge: GameObject?, layerMask: Int, exclude: IPhysicsBody3D?,
    ): Boolean {
        val half = clearance / 2f
        val centre = Vector3f(edge).fma(-half, wallNormal).fma(half + CLEARANCE_LIFT, u)
        val box = ColliderShape.Box(Vector3f(half, half, half))
        return queries.overlap(box, centre, rotation, layerMask, exclude).none { it !== ledge }
    }

    companion object {
        val UP: Vector3f get() = Vector3f(0f, 1f, 0f)

        /** Radius of a palm-sized sphere, in metres. */
        const val DEFAULT_HAND_RADIUS = 0.06f

        /** A sphere for [ScenePhysicsQueries.shapeCast]: a capsule with no length, as `PhysicsSystem.sphereCast` uses. */
        fun sphere(radius: Float): ColliderShape = ColliderShape.Capsule(radius, SPHERE_HEIGHT, 1)

        private const val SPHERE_HEIGHT = 1e-3f
        private const val EPSILON = 1e-6f
        /** How far under the top surface the wall ray runs. */
        private const val WALL_DROP = 0.05f
        /** The top rays start this far above the search volume, so a top at maxHeight is still hit. */
        private const val TOP_START = 0.05f
        /** The clearance box floats this far above the top, clear of collision margins. */
        private const val CLEARANCE_LIFT = 0.05f
        /** A wall face may lean this much (|normal · up|) before it stops counting as a wall. */
        private const val MAX_WALL_TILT = 0.5f
    }
}

/**
 * Keeps the last good probe result for [frames] calls after the probe stops finding one (ANI-28 §7), so a target
 * that flickers out for a frame does not pop the limb.
 */
class ProbeHold<T : Any>(private val frames: Int = 3) {
    private var last: T? = null
    private var missed = 0

    /** [found] when there is one, else the last good result while it is fresh, else null. */
    fun update(found: T?): T? {
        if (found != null) {
            last = found
            missed = 0
            return found
        }
        missed++
        if (missed > frames) last = null
        return last
    }

    fun reset() {
        last = null
        missed = 0
    }
}
