package com.pafoid.skate.engine.gameplay.ai

/** What an enemy AI is doing; `AiStep` moves between them. */
enum class AiState {
    /** Stands, looking around now and then. */
    IDLE,

    /** Walks its patrol route, or wanders round its start. */
    PATROL,

    /** Turns to a target it just noticed, for its reaction time. */
    ALERT,

    /** Walks to a noise or to where the target was last known, and looks around. */
    INVESTIGATE,

    /** Runs along the path to the target. */
    CHASE,

    /** Faces the target and fires. */
    ATTACK,

    /** Runs away from the threat for a while. */
    FLEE,

    /** Dead: does nothing more. */
    DEAD,
}
