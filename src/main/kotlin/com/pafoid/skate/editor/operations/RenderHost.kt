package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.scripting.modules.ProjectModuleHost
import com.pafoid.skate.engine.ui.UiInsets
import org.joml.Vector3f
import java.io.File

interface RenderHost : AutoCloseable {
    fun capture(request: CaptureRequest): CaptureOutcome

    fun exportReplay(request: ReplayVideoRequest, progress: ReplayProgress): ReplayVideoOutcome =
        throw OpFailure("This render host does not export replays")

    override fun close()

    companion object {
        const val NO_DISPLAY = "needs a GPU and a desktop session"
    }
}

sealed interface CaptureViewSpec {
    data object Game : CaptureViewSpec

    data class Camera(val path: String) : CaptureViewSpec

    data class Free(val position: Vector3f, val yaw: Float, val pitch: Float, val fov: Float) : CaptureViewSpec

    data class LookAt(val position: Vector3f, val target: String, val fov: Float) : CaptureViewSpec
}

data class CaptureRequest(
    val project: Project,
    val sceneName: String,
    val snapshot: ScenePlaySnapshot,
    val otherScenes: List<ScenePlaySnapshot>,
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
    val language: String? = null,
    val quality: CaptureQuality = CaptureQuality.MEDIUM,
    val safeArea: UiInsets = UiInsets.NONE,
    val logTo: LoggerService? = null,
    val module: ProjectModuleHost? = null,
) {
    init {
        require(shots.isNotEmpty() && shots == shots.distinct().sorted() && shots.first() >= 0) { "shots must be sorted distinct frames >= 0: $shots" }
        require(sheetShots == null || (sheetShots.isNotEmpty() && shots.containsAll(sheetShots))) { "sheet shots must be shots: $sheetShots" }
    }

    val lastFrame: Int get() = shots.last()

    fun shotFile(index: Int, frame: Int): File =
        File(framesDir, if (sequence) SEQUENCE_PATTERN.format(index) else "frame-%04d.png".format(frame))

    fun onSheet(frame: Int): Boolean = sheet && (sheetShots == null || frame in sheetShots)

    companion object {
        const val SEQUENCE_PATTERN = "frame-%05d.png"
    }
}

data class CaptureOutcome(
    val shots: List<Shot>,
    val sheet: File?,
    val run: ScenePlayer.Run,
    val errors: List<String>,
    val warnings: List<String>,
) {
    data class Shot(val frame: Int, val file: File)
}
