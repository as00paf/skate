package com.pafoid.skate.engine.gameplay.replay

import com.pafoid.skate.engine.render.video.VideoPreset
import kotlinx.serialization.Serializable

/**
 * A project's replay settings: what its scenes record unless their [ReplayComponent] says otherwise, and what a video
 * export starts with. Immutable: a change replaces [com.pafoid.skate.engine.core.Engine.replayOptions].
 */
@Serializable
data class ReplayOptions(
    /** Seconds of play a scene keeps for its replay. */
    val seconds: Float = DEFAULT_REPLAY_SECONDS,
    /** Frames recorded per second. */
    val recordRate: Float = DEFAULT_REPLAY_RECORD_RATE,
    /** The preset the Replay screen selects first. */
    val preset: VideoPreset = VideoPreset.SHARE,
    /** Whether videos show the game's UI unless the player hides it. */
    val hud: Boolean = false,
    /** Desktop folder that holds the game's video folder, see `replayVideosDirectory`; blank is the player's Videos. */
    val outputFolder: String = "",
    /** Seconds the editor's Export last seconds button exports. */
    val exportSeconds: Float = DEFAULT_REPLAY_EXPORT_SECONDS,
) {
    /** These settings with every number inside its range. */
    fun normalized(): ReplayOptions = copy(
        seconds = seconds.within(REPLAY_SECONDS_RANGE, DEFAULT_REPLAY_SECONDS),
        recordRate = recordRate.within(REPLAY_RECORD_RATE_RANGE, DEFAULT_REPLAY_RECORD_RATE),
        outputFolder = outputFolder.trim(),
        exportSeconds = exportSeconds.within(REPLAY_EXPORT_SECONDS_RANGE, DEFAULT_REPLAY_EXPORT_SECONDS),
    )
}

private fun Float.within(range: ClosedFloatingPointRange<Float>, default: Float): Float =
    if (isNaN()) default else coerceIn(range)

const val DEFAULT_REPLAY_SECONDS = 60f
const val DEFAULT_REPLAY_RECORD_RATE = 30f
const val DEFAULT_REPLAY_EXPORT_SECONDS = 15f
val REPLAY_SECONDS_RANGE = 5f..300f
val REPLAY_RECORD_RATE_RANGE = 10f..120f
val REPLAY_EXPORT_SECONDS_RANGE = 1f..300f
