package com.pafoid.skate.engine.audio

import kotlinx.serialization.Serializable

/** What an audio source does while the game is paused. */
@Serializable
enum class PausePlayback {
    /** [PLAY] on the Music and UI buses, [HOLD] on the others. */
    AUTO,

    /** Stops with the game and goes on where it was when the game resumes. */
    HOLD,

    /** Goes on, and can be started, stopped and faded. */
    PLAY,
}
