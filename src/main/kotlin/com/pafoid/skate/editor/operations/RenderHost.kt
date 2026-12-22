package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.ui.UiInsets
import org.joml.Vector3f
import java.io.File

/**
 * Draws for the pixel operations ([Operation.needsDisplay]): one hidden window, RHI device and engine per session,
 * opened on first use ([EditorSession.renderHost]) and closed with the session. GL work stays on the host's own
 * render thread, so a long-lived MCP server keeps one window for every call. The implementation lives outside
 * `editor/operations` (`editor.capture.GlRenderHost`): operations import no windowing or UI code.
 */
interface RenderHost : AutoCloseable {
    /** Plays [request]'s scene copy at a fixed step and writes a PNG at each requested frame. */
    fun capture(request: CaptureRequest): CaptureOutcome

    fun exportReplay(request: ReplayVideoRequest, progress: ReplayProgress): ReplayVideoOutcome =
        throw OpFailure("This render host does not export replays")

    override fun close()

    companion object {
        /** The start of the failure a pixel operation reports when no window or GL context can be created. */
        const val NO_DISPLAY = "needs a GPU and a desktop session"
    }
}

/** What a capture draws from. Angles in degrees, as on a camera entity's rotation (X pitch, Y yaw). */
sealed interface CaptureViewSpec {
    /** The scene's active game camera. */
    data object Game : CaptureViewSpec

    /** An entity with a camera component, by path in the scene. */
    data class Camera(val path: String) : CaptureViewSpec

    /** A free camera at [position]; [pitch] above 0 looks down, [yaw] 0 looks along -Z. */
    data class Free(val position: Vector3f, val yaw: Float, val pitch: Float, val fov: Float) : CaptureViewSpec

    /** A free camera at [position] that keeps looking at the entity [target] (a path) while the copy plays. */
    data class LookAt(val position: Vector3f, val target: String, val fov: Float) : CaptureViewSpec
}

/**
 * One `scene.capture` or `scene.record` run. [snapshot] is the session's scene as it is now (unsaved edits included);
 * [shots] are sorted, distinct frame numbers (0 is the loaded state). Shots go to [framesDir]: `frame-<frame>.png`
 * (4 digits), or with [sequence] `frame-<index>.png` (5 digits, the shot's index from 0, the numbered sequence a
 * video encoder reads). With [sheet], `sheet.png` in [outDir] shows [sheetShots] (null: every shot).
 */
data class CaptureRequest(
    val projectFile: File,
    val sceneName: String,
    val snapshot: ScenePlaySnapshot,
    val shots: List<Int>,
    val dt: Float,
    val width: Int,
    val height: Int,
    val view: CaptureViewSpec,
    val ui: Boolean,
    val timeline: InputTimeline?,
    val outDir: File,
    val sheet: Boolean,
    val framesDir: File = outDir,
    val sequence: Boolean = false,
    val sheetShots: List<Int>? = null,
    /** Locale of the game UI text; null keeps the host's current one. */
    val language: String? = null,
    /** The game UI's safe area in image pixels (a simulated phone notch). */
    val safeArea: UiInsets = UiInsets.NONE,
) {
    init {
        require(shots.isNotEmpty() && shots == shots.distinct().sorted() && shots.first() >= 0) { "shots must be sorted distinct frames >= 0: $shots" }
        require(sheetShots == null || (sheetShots.isNotEmpty() && shots.containsAll(sheetShots))) { "sheet shots must be shots: $sheetShots" }
    }

    val lastFrame: Int get() = shots.last()

    /** Where the shot of [frame], the [index]th shot, is written. */
    fun shotFile(index: Int, frame: Int): File =
        File(framesDir, if (sequence) SEQUENCE_PATTERN.format(index) else "frame-%04d.png".format(frame))

    /** True when [frame]'s shot is on the sheet. */
    fun onSheet(frame: Int): Boolean = sheet && (sheetShots == null || frame in sheetShots)

    companion object {
        /** The numbered file names of a [sequence] (a printf pattern, as ffmpeg reads it). */
        const val SEQUENCE_PATTERN = "frame-%05d.png"
    }
}

/** [errors] and [warnings]: logged while the copy played, script errors included. */
data class CaptureOutcome(
    val shots: List<Shot>,
    val sheet: File?,
    val run: ScenePlayer.Run,
    val errors: List<String>,
    val warnings: List<String>,
) {
    data class Shot(val frame: Int, val file: File)
}
