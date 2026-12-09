package com.pafoid.skate.engine.gameplay.navigation

import org.joml.Vector3f

/** What a nav agent is doing. */
enum class NavAgentStatus {
    /** No destination. */
    IDLE,

    /** Waiting for its first path. */
    PLANNING,

    /** Walking its path. */
    MOVING,

    /** Within stopping distance of the destination. */
    ARRIVED,

    /** At the end of a partial path: the destination cannot be reached from here. */
    UNREACHABLE,

    /** There is no baked navigation under it. */
    NO_NAVIGATION,
}

/** Runtime state of a nav agent: its destination, path, and the velocity avoidance chose (not saved). */
class NavAgentState {
    val destination = Vector3f()
    var hasDestination = false
    var path: NavPath? = null
    /** Index in [path]'s points of the corner walked to. */
    var corner = 0
    /** Destination the current path (or the pending request) was asked for. */
    val plannedFor = Vector3f()
    var pending: NavPathRequest? = null
    var sinceRepath = 0f
    /** Velocity chosen last frame (m/s, X/Z), what other agents see. */
    val velocity = Vector3f()

    fun clear() {
        hasDestination = false
        path = null
        corner = 0
        pending = null
        sinceRepath = 0f
        velocity.zero()
    }
}
