package com.pafoid.skate.engine.gameplay.replay

import com.pafoid.skate.engine.ecs.components.SceneComponent
import com.pafoid.skate.engine.ecs.replay.ReplaySettings
import kotlinx.serialization.Serializable

/** The cameras a replay can be watched through; the player switches between them while it plays. */
enum class ReplayCameraMode {
    /** What the player saw: the recorded game camera, its lens included. */
    GAME,

    /** A smoothed camera behind the replay's target. */
    FOLLOW,

    /** Turns around the replay's target with the look input, zooms with the wheel or the bumpers. */
    ORBIT,

    /** Flies freely with the move and look input. */
    FREE;

    /** The next mode in the cycle, back to the first after the last. */
    fun next(): ReplayCameraMode = entries[(ordinal + 1) % entries.size]
}

/**
 * Records the scene for replays: a scene with this component keeps the last [seconds] of play in memory, and the
 * replay cameras use its tuning. A scene without it records nothing.
 */
@Serializable
data class ReplayComponent(
    var seconds: Float = DEFAULT_REPLAY_SECONDS,
    var recordRate: Float = DEFAULT_REPLAY_RECORD_RATE,
    var camera: ReplayCameraMode = ReplayCameraMode.GAME,
    /** Followed and orbited object; blank: the follow camera's target, else the first player. */
    var targetName: String = "",
    var followDistance: Float = 4.5f,
    var followHeight: Float = 1.4f,
    var followPitch: Float = 12f,
    var followSharpness: Float = 4f,
    var orbitDistance: Float = 5f,
    var orbitMinDistance: Float = 1.5f,
    var orbitMaxDistance: Float = 15f,
    var orbitMinPitch: Float = -10f,
    var orbitMaxPitch: Float = 80f,
    /** Metres one zoom step (a wheel notch) moves the orbit camera. */
    var orbitZoomStep: Float = 0.5f,
    var freeSpeed: Float = 6f,
    var freeFastMultiplier: Float = 3f,
    /** Degrees per mouse pixel. */
    var lookSensitivity: Float = 0.15f,
    /** Degrees per second at full stick. */
    var stickLookSpeed: Float = 120f,
) : SceneComponent() {

    /** The recorder's buffer size; invalid values fall back to the defaults. */
    fun settings(): ReplaySettings = ReplaySettings(
        seconds = seconds.takeIf { it > 0f } ?: DEFAULT_REPLAY_SECONDS,
        recordRate = recordRate.takeIf { it > 0f } ?: DEFAULT_REPLAY_RECORD_RATE,
    )
}

const val DEFAULT_REPLAY_SECONDS = 60f
const val DEFAULT_REPLAY_RECORD_RATE = 30f
