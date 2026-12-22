package com.pafoid.skate.engine.ecs.replay

import kotlin.math.ceil

/**
 * Size of the replay buffer. Everything is preallocated from these numbers, so recording never allocates; when a
 * scene moves more than planned, the oldest frames are dropped first and the buffer holds less than [seconds].
 */
data class ReplaySettings(
    /** Length of the rolling buffer. */
    val seconds: Float = 60f,
    /** Frames recorded per second; playback interpolates between them. */
    val recordRate: Float = 30f,
    /** Entities expected to move in an average frame (transform records per frame). */
    val movingEntities: Int = 256,
    /** Entities expected in the scene: the size of a full transform keyframe. */
    val entities: Int = 2048,
    /** Frames between two full transform keyframes; playback seeks from the keyframe before the wanted frame. */
    val keyframeInterval: Int = 60,
    /** Spawn and despawn events kept. */
    val lifecycleEvents: Int = 16384,
) {
    init {
        require(seconds > 0f && recordRate > 0f) { "seconds and recordRate must be positive" }
        require(movingEntities > 0 && entities > 0 && keyframeInterval > 0 && lifecycleEvents > 0) {
            "replay sizes must be positive"
        }
    }

    /** Frame slots: the buffer length plus one keyframe interval, so a full [seconds] stays seekable. */
    val frames: Int get() = ceil(seconds * recordRate).toInt() + keyframeInterval + 1

    /** Transform records: every frame's movers plus every keyframe in the buffer. */
    val transformRecords: Int get() = frames * movingEntities + (frames / keyframeInterval + 2) * entities
}
