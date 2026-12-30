package com.pafoid.skate.engine.terrain.surface

/** Why a mesh that asks for trails has none. */
enum class TrailObstacle {
    /** No collider, or no rigid body to give it to the physics: nothing touches the mesh. */
    COLLIDER,

    /** Its material's surface cannot be pressed. */
    SURFACE,
    MOVES,
    SEE_THROUGH,

    /** Its material's shader does not draw them. */
    SHADER,
}
