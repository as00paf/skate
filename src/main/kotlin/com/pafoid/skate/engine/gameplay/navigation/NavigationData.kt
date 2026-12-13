package com.pafoid.skate.engine.gameplay.navigation

import org.joml.Vector3f

/** An interface so a polygon navmesh can replace [NavGrid] later. */
interface NavigationData {

    /** Both ends snap to the nearest walkable floor. Unbounded work. */
    fun findPath(from: Vector3f, to: Vector3f): NavPath

    /** Null when none. */
    fun nearestWalkable(position: Vector3f, maxDistance: Float, dest: Vector3f = Vector3f()): Vector3f?

    fun raycast(from: Vector3f, to: Vector3f): Boolean

    /** Within a step of the floor. */
    fun isWalkable(position: Vector3f): Boolean
}

enum class NavPathStatus {
    COMPLETE,

    /** The path ends at the reachable point nearest the goal. */
    PARTIAL,

    /** The start, or for a goal every point near it, is off the walkable floor. */
    FAILED,
}

/** Empty when [status] is [NavPathStatus.FAILED]. */
data class NavPath(val points: List<Vector3f>, val status: NavPathStatus) {
    val partial: Boolean get() = status == NavPathStatus.PARTIAL

    val length: Float get() = points.zipWithNext { a, b -> a.distance(b) }.sum()
}

val NO_PATH = NavPath(emptyList(), NavPathStatus.FAILED)
