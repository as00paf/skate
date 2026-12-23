package com.pafoid.skate.engine.scripting.api

/**
 * `ctx.replay`: the scene's replay and its video export, as the pause menu's Replay screen has them. A scene records
 * one when its root has a Replay component. Nothing here throws: a game without a replay, or a platform that makes no
 * videos, answers false or a [ScriptReplayVideo.code].
 *
 * While a replay shows or is exported the game stands still: scripts get their events and these callbacks but no
 * updates. An object a script moves or hides then goes back when the game resumes.
 */
interface ScriptReplay {
    /** True when there is something to replay: the scene records one and has played a moment. */
    val isAvailable: Boolean

    /** True when this platform makes videos; false in headless runs. */
    val canExport: Boolean

    /** Seconds recorded, up to the length the Replay component keeps. */
    val seconds: Float

    /** True while the Replay screen is open. */
    val isOpen: Boolean

    /** True while an export started by a script runs. */
    val isExporting: Boolean

    /** The values `preset` takes in [export]: `share` (1080p, 30 fps), `smooth` (1080p, 60 fps), `small` (720p). */
    val presets: List<String>

    /**
     * Opens the Replay screen after this frame. Closing it resumes the game, or shows the pause menu again when that
     * was open. False when there is nothing to replay or a video is being exported.
     */
    fun open(): Boolean

    /**
     * Exports from [start] to [end] seconds of the recording to a video in the player's videos folder, without the
     * Replay screen. Both are limited to what is recorded, and at least half a second must lie between them. [hud]
     * draws the game's UI into the video, as it looks during the export. [onProgress] gets 0 to 1 and one of
     * [ScriptReplayStages] each frame. [onDone] always runs once, later, after the game has resumed.
     */
    @Suppress("LongParameterList")
    fun export(
        preset: String = "share",
        start: Float = 0f,
        end: Float = Float.MAX_VALUE,
        hud: Boolean = false,
        onProgress: (progress: Float, stage: String) -> Unit = { _, _ -> },
        onDone: (ScriptReplayVideo) -> Unit = {},
    )

    /**
     * Cancels the export a script started: its `onDone` gets [ScriptReplayCodes.CANCELLED] and no file is left. False
     * when none runs. A video that is already being saved is saved.
     */
    fun cancel(): Boolean
}

/**
 * How an export ended. [ok] true: [name] is the file's name to show the player and [uri] where it is. False: [code]
 * is one of [ScriptReplayCodes]; [neededMegabytes] and [freeMegabytes] are set for `not_enough_space`.
 */
class ScriptReplayVideo(
    val ok: Boolean,
    val code: String,
    val name: String = "",
    val uri: String = "",
    val neededMegabytes: Int = 0,
    val freeMegabytes: Int = 0,
)

/** What an export is doing, in order. */
object ScriptReplayStages {
    const val PREPARING = "preparing"
    const val SOUND = "sound"
    const val PICTURE = "picture"
    const val SAVING = "saving"
}

/** The values of [ScriptReplayVideo.code]; they never change, so a game can pick its message by them. */
object ScriptReplayCodes {
    const val SAVED = "saved"

    /** The scene records no replay, or has recorded nothing yet. */
    const val NO_REPLAY = "no_replay"

    /** This platform, or this run, makes no videos. */
    const val UNSUPPORTED = "unsupported"

    /** Another export runs, or the Replay screen is open. */
    const val BUSY = "busy"

    /** The preset is not one of [ScriptReplay.presets]. */
    const val INVALID_PRESET = "invalid_preset"

    /** Less than half a second of the recording lies between the start and the end, or one is not a number. */
    const val INVALID_CLIP = "invalid_clip"

    /** The disk cannot hold the video. */
    const val NOT_ENOUGH_SPACE = "not_enough_space"

    /** The disk filled up while the video was written. */
    const val DISK_FULL = "disk_full"

    /** Cancelled, or the scene was left. */
    const val CANCELLED = "cancelled"

    /** Anything else; the console has the details. */
    const val FAILED = "failed"
}

/** No replay (tests, tools): every call is refused at once. */
object NoScriptReplay : ScriptReplay {
    override val isAvailable: Boolean get() = false
    override val canExport: Boolean get() = false
    override val seconds: Float get() = 0f
    override val isOpen: Boolean get() = false
    override val isExporting: Boolean get() = false
    override val presets: List<String> get() = emptyList()
    override fun open(): Boolean = false
    override fun export(
        preset: String,
        start: Float,
        end: Float,
        hud: Boolean,
        onProgress: (progress: Float, stage: String) -> Unit,
        onDone: (ScriptReplayVideo) -> Unit,
    ) = onDone(ScriptReplayVideo(ok = false, ScriptReplayCodes.NO_REPLAY))

    override fun cancel(): Boolean = false
}
