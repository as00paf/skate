package com.pafoid.skate.engine.gameplay.ai

enum class AiState {
    IDLE,

    /** Walks its patrol route, or wanders round its start. */
    PATROL,

    /** Turns to a new target for its reaction time. */
    ALERT,

    /** Walks to a noise or the target's last known position. */
    INVESTIGATE,

    CHASE,

    ATTACK,

    FLEE,

    DEAD,
}
