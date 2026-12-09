package com.pafoid.skate.engine.gameplay.navigation

import org.joml.Vector3f

/**
 * Walkable space of a level and the queries agents need. [NavGrid] is the engine's implementation; the
 * interface leaves room for a polygon navmesh later.
 */
interface NavigationData {

    /** A path from [from] to [to], both snapped to the nearest walkable floor; see [NavPathStatus]. Unbounded work. */
    fun findPath(from: Vector3f, to: Vector3f): NavPath

    /** The walkable floor point nearest [position] within [maxDistance] (m), written into [dest]; null when none. */
    fun nearestWalkable(position: Vector3f, maxDistance: Float, dest: Vector3f = Vector3f()): Vector3f?

    /** True when an agent can walk straight from [from] to [to] (both on the floor) without leaving walkable ground. */
    fun raycast(from: Vector3f, to: Vector3f): Boolean

    /** True when [position] stands on walkable floor (within a step of it). */
    fun isWalkable(position: Vector3f): Boolean
}

enum class NavPathStatus {
    /** The path reaches the goal. */
    COMPLETE,

    /** The goal cannot be reached: the path ends at the reachable point nearest it. */
    PARTIAL,

    /** No path: the start (or, for a goal, every point near it) is off the walkable floor. */
    FAILED,
}

/** Corner points of a path on the floor, start first; empty when [status] is [NavPathStatus.FAILED]. */
data class NavPath(val points: List<Vector3f>, val status: NavPathStatus) {
    val partial: Boolean get() = status == NavPathStatus.PARTIAL

    /** Walking length along [points] (m). */
    val length: Float get() = points.zipWithNext { a, b -> a.distance(b) }.sum()
}

val NO_PATH = NavPath(emptyList(), NavPathStatus.FAILED)
