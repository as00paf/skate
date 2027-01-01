package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.video.VideoEncoder
import com.pafoid.skate.engine.render.video.VideoSpec
import com.pafoid.skate.engine.scripting.modules.ProjectModuleHost
import java.io.File
import kotlin.math.ceil

enum class ReplayVideoCamera { GAME, RECORDED }

data class ReplayRange(val start: Double, val end: Double) {
    val seconds: Double get() = end - start

    fun framesToRecord(dt: Float, fps: Int): Int = ceil((end + 1.0 / fps) / dt.toDouble()).toInt() + 1

    companion object {
        fun of(from: Double, to: Double, dt: Float): ReplayRange {
            val start = maxOf(from, dt.toDouble())
            return ReplayRange(start, start + (to - from))
        }
    }
}

data class ReplayVideoRequest(
    val project: Project,
    val sceneName: String,
    val snapshot: ScenePlaySnapshot,
    val otherScenes: List<ScenePlaySnapshot>,
    val dt: Float,
    val timeline: InputTimeline?,
    val range: ReplayRange,
    val video: VideoSpec,
    val encoder: VideoEncoder,
    val camera: ReplayVideoCamera,
    val ui: Boolean,
    val sound: Boolean,
    val language: String?,
    val quality: CaptureQuality = CaptureQuality.MEDIUM,
    val logTo: LoggerService? = null,
    val module: ProjectModuleHost? = null,
) {
    val frames: Int get() = range.framesToRecord(dt, video.fps)
}

data class ReplayVideoOutcome(
    val run: ScenePlayer.Run,
    val file: File,
    val range: ReplayRange,
    val videoFrames: Int,
    val errors: List<String>,
    val warnings: List<String>,
)

enum class ReplayPhase { PLAY, SOUND, VIDEO }

fun interface ReplayProgress {
    fun report(phase: ReplayPhase, done: Int, total: Int)
}

class SteppedReplayProgress(private val steps: Int = STEPS, private val log: (String) -> Unit) : ReplayProgress {
    private var phase: ReplayPhase? = null
    private var step = 0
    private var lastDone = 0

    override fun report(phase: ReplayPhase, done: Int, total: Int) {
        if (phase != this.phase || done < lastDone) {
            this.phase = phase
            step = 0
        }
        lastDone = done
        val reached = done * steps / total
        if (reached <= step) return
        step = reached
        log("Replay export, ${phase.name.lowercase()}: ${reached * PERCENT / steps} % ($done of $total frames)")
    }

    private companion object {
        const val STEPS = 10
        const val PERCENT = 100
    }
}
