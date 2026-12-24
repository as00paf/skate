package com.pafoid.skate.engine.gameplay.replay

import com.pafoid.skate.engine.ecs.components.Range
import com.pafoid.skate.engine.ecs.components.SceneComponent
import com.pafoid.skate.engine.ecs.replay.DEFAULT_REPLAY_POSE_MEMORY_MB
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
    /** 0: the project's [ReplayOptions.seconds]. */
    @Range(min = 0.0) var seconds: Float = 0f,
    /** 0: the project's [ReplayOptions.recordRate]. */
    @Range(min = 0.0, max = 120.0) var recordRate: Float = 0f,
    /** Most megabytes of character poses kept; a scene that needs more keeps fewer [seconds]. */
    @Range(min = 1.0) var poseMemoryMb: Int = DEFAULT_REPLAY_POSE_MEMORY_MB,
    var camera: ReplayCameraMode = ReplayCameraMode.GAME,
    /** Followed and orbited object; blank: the follow camera's target, else the first player. */
    var targetName: String = "",
    @Range(min = 0.0) var followDistance: Float = 4.5f,
    @Range(min = 0.0) var followHeight: Float = 1.4f,
    @Range(min = -89.0, max = 89.0) var followPitch: Float = 12f,
    @Range(min = 0.0) var followSharpness: Float = 4f,
    @Range(min = 0.0) var orbitDistance: Float = 5f,
    @Range(min = 0.0) var orbitMinDistance: Float = 1.5f,
    @Range(min = 0.0) var orbitMaxDistance: Float = 15f,
    @Range(min = -89.0, max = 89.0) var orbitMinPitch: Float = -10f,
    @Range(min = -89.0, max = 89.0) var orbitMaxPitch: Float = 80f,
    /** Metres one zoom step (a wheel notch) moves the orbit camera. */
    @Range(min = 0.0) var orbitZoomStep: Float = 0.5f,
    @Range(min = 0.0) var freeSpeed: Float = 6f,
    @Range(min = 0.0) var freeFastMultiplier: Float = 3f,
    /** Degrees per mouse pixel. */
    @Range(min = 0.0) var lookSensitivity: Float = 0.15f,
    /** Degrees per second at full stick. */
    @Range(min = 0.0) var stickLookSpeed: Float = 120f,
) : SceneComponent() {

    /** The recorder's buffer size; what this component leaves at 0 comes from the [project]. */
    fun settings(project: ReplayOptions): ReplaySettings = ReplaySettings(
        seconds = seconds.takeIf { it > 0f } ?: project.seconds,
        recordRate = recordRate.takeIf { it > 0f } ?: project.recordRate,
        poseMemoryMb = poseMemoryMb.takeIf { it > 0 } ?: DEFAULT_REPLAY_POSE_MEMORY_MB,
    )
}
