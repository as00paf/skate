package com.pafoid.skate.engine.gameplay.navigation

import org.joml.Vector3f

enum class NavAgentStatus {
    IDLE,

    PLANNING,

    MOVING,

    ARRIVED,

    /** At the end of a partial path. */
    UNREACHABLE,

    NO_NAVIGATION,
}

/** Not saved. */
class NavAgentState {
    val destination = Vector3f()
    var hasDestination = false
    var path: NavPath? = null
    var corner = 0
    val plannedFor = Vector3f()
    var pending: NavPathRequest? = null
    var sinceRepath = 0f
    /** m/s on X/Z; what other agents see. */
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
