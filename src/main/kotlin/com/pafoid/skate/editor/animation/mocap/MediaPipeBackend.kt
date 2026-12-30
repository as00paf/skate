package com.pafoid.skate.editor.animation.mocap

import com.pafoid.skate.editor.settings.MocapSettings
import com.pafoid.skate.engine.animation.mocap.LandmarkSequence
import com.pafoid.skate.engine.animation.mocap.MediaPipeJson
import com.pafoid.skate.engine.assets.serialization.float
import com.pafoid.skate.engine.assets.serialization.int
import com.pafoid.skate.engine.assets.serialization.string
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

class MocapException(message: String) : Exception(message)

data class SetupCheck(
    val ok: Boolean,
    val python: String? = null,
    val mediapipe: String? = null,
    val opencv: String? = null,
    val api: String? = null,
    val problem: String? = null,
    val hint: SetupHint? = null,
    val model: String? = null,
    val fallback: String? = null,
    val modelPending: Boolean = false,
)

enum class SetupHint { INSTALL_PYTHON, INSTALL_MEDIAPIPE, MODEL_FILE, UPDATE_MEDIAPIPE, OTHER }

data class PreviewFrames(val dir: File, val totalFrames: Int, val frames: IntArray) {
    fun file(frame: Int) = File(dir, "f_%06d.jpg".format(frame))
}

data class VideoInfo(val fps: Float, val frames: Int, val width: Int, val height: Int, val duration: Float, val thumbnail: File?)

class MediaPipeBackend(
    private val runner: MocapProcessRunner,
    private val settings: () -> MocapSettings,
    private val models: PoseModelStore,
    private val script: () -> File = MocapScripts::mediaPipe,
) {
    fun checkSetup(
        cancel: AtomicBoolean = AtomicBoolean(false),
        download: Boolean = true,
        onModelProgress: (Float) -> Unit = {},
    ): SetupCheck {
        val tools = if (models.needsDownload(settings().modelPath)) checkTools(cancel) else null
        return if (tools != null && (!tools.ok || !download)) tools else checkModel(cancel, onModelProgress)
    }

    private fun checkModel(cancel: AtomicBoolean, onModelProgress: (Float) -> Unit): SetupCheck {
        val (model, modelError) = model(cancel, onModelProgress)
        val result = runner.run(argv("check", modelArgs(model)), cancel = cancel)
        if (result.ok) {
            val m = result.messages.lastOrNull() ?: JsonObject(emptyMap())
            val fallback = listOfNotNull(modelError, m.string("fallback")).joinToString(" ").ifEmpty { null }
            return SetupCheck(
                true,
                m.string("python"),
                m.string("mediapipe"),
                m.string("opencv"),
                m.string("api"),
                model = m.string("model"),
                fallback = fallback,
            )
        }
        val problem = withModelError(result.errorSummary(), modelError)
        return SetupCheck(false, problem = problem, hint = hintFor(problem))
    }

    private fun checkTools(cancel: AtomicBoolean): SetupCheck {
        val result = runner.run(argv("versions", emptyList()), cancel = cancel)
        if (!result.ok) return result.errorSummary().let { SetupCheck(false, problem = it, hint = hintFor(it)) }
        val m = result.messages.lastOrNull() ?: JsonObject(emptyMap())
        return SetupCheck(true, m.string("python"), m.string("mediapipe"), m.string("opencv"), modelPending = true)
    }

    fun probe(video: File, thumbnail: File): VideoInfo {
        thumbnail.parentFile?.mkdirs()
        val result = runner.run(argv("probe", listOf("--input", video.absolutePath, "--thumbnail", thumbnail.absolutePath)))
        if (!result.ok) throw MocapException(result.errorSummary())
        val m = result.messages.lastOrNull() ?: throw MocapException("The video probe returned nothing")
        val fps = m.float("fps") ?: 30f
        return VideoInfo(
            fps = fps,
            frames = m.int("frames") ?: 0,
            width = m.int("width") ?: 0,
            height = m.int("height") ?: 0,
            duration = m.float("duration") ?: 0f,
            thumbnail = thumbnail.takeIf { it.isFile },
        )
    }

    fun previewFrames(video: File, dir: File, cancel: AtomicBoolean, maxFrames: Int = 900, onProgress: (Float) -> Unit = {}): PreviewFrames {
        val done = File(dir, DONE_MARKER)
        if (!done.isFile) {
            dir.deleteRecursively()
            dir.mkdirs()
            val result = runner.run(
                argv("frames", listOf("--input", video.absolutePath, "--dir", dir.absolutePath, "--max-frames", maxFrames.toString())),
                cancel = cancel, onProgress = onProgress,
            )
            if (result.cancelled) throw MocapException("cancelled")
            if (!result.ok) throw MocapException(result.errorSummary())
            val total = result.messages.lastOrNull()?.int("frames") ?: 0
            done.writeText(total.toString())
        }
        val frames = dir.listFiles().orEmpty().mapNotNull { FRAME_FILE.matchEntire(it.name)?.groupValues?.get(1)?.toInt() }.sorted().toIntArray()
        val total = done.readText().trim().toIntOrNull()?.takeIf { it > 0 } ?: ((frames.lastOrNull() ?: 0) + 1)
        return PreviewFrames(dir, total, frames)
    }

    fun extract(
        video: File, output: File, cancel: AtomicBoolean,
        onModelProgress: (Float) -> Unit = {}, range: IntRange? = null, onProgress: (Float) -> Unit,
    ): LandmarkSequence {
        output.parentFile?.mkdirs()
        if (models.needsDownload(settings().modelPath)) {
            checkTools(cancel).problem?.let { throw MocapException(it) }
        }
        val (model, modelError) = model(cancel, onModelProgress)
        if (cancel.get()) throw MocapException("cancelled")
        val result = runner.run(
            argv("extract", listOf("--input", video.absolutePath, "--output", output.absolutePath) + modelArgs(model) + rangeArgs(range)),
            cancel = cancel, onProgress = onProgress,
        )
        if (result.cancelled) throw MocapException("cancelled")
        if (!result.ok) throw MocapException(withModelError(result.errorSummary(), modelError))
        if (!output.isFile) throw MocapException("The pose estimator wrote no landmark file")
        return MediaPipeJson.parse(output.readText())
    }

    internal fun argv(command: String, args: List<String>): List<String> =
        listOf(settings().pythonPath, script().absolutePath, command) + args

    private fun modelArgs(model: File?) = model?.let { listOf("--model", it.absolutePath) } ?: emptyList()

    private fun model(cancel: AtomicBoolean, onProgress: (Float) -> Unit): Pair<File?, String?> = try {
        models.resolve(settings().modelPath, cancel, onProgress) to null
    } catch (e: MocapException) {
        if (cancel.get()) throw e
        null to e.message
    }

    private fun withModelError(problem: String, modelError: String?) =
        if (modelError == null || problem.contains(modelError)) problem else "$modelError $problem"

    companion object {
        const val NO_API = "No MediaPipe pose API works"
        private const val DONE_MARKER = "done.txt"
        private val FRAME_FILE = Regex("""f_(\d+)\.jpg""")
        private val MODEL_PROBLEMS = listOf("download the pose model", "model file not found", "no pose_landmarker model")

        fun hintFor(problem: String): SetupHint = when {
            problem.contains("Microsoft Store", ignoreCase = true) || problem.contains("Python was not found", ignoreCase = true) ||
                problem.contains("Could not start") -> SetupHint.INSTALL_PYTHON
            problem.contains("not installed", ignoreCase = true) -> SetupHint.INSTALL_MEDIAPIPE
            MODEL_PROBLEMS.any { problem.contains(it, ignoreCase = true) } -> SetupHint.MODEL_FILE
            problem.contains(NO_API) -> SetupHint.UPDATE_MEDIAPIPE
            else -> SetupHint.OTHER
        }
    }
}

private fun rangeArgs(range: IntRange?) = range?.let {
    require(it.first >= 0 && it.last >= it.first) { "Invalid trim range $it" }
    listOf("--start-frame", it.first.toString(), "--end-frame", it.last.toString())
} ?: emptyList()

object MocapScripts {
    private const val RESOURCE = "/mocap/mediapipe_extract.py"

    fun mediaPipe(): File {
        val dir = File(System.getProperty("java.io.tmpdir"), "skate-mocap").apply { mkdirs() }
        val file = File(dir, "mediapipe_extract.py")
        val bytes = MocapScripts::class.java.getResourceAsStream(RESOURCE)?.use { it.readBytes() }
            ?: throw MocapException("The editor is missing $RESOURCE")
        if (!file.isFile || !file.readBytes().contentEquals(bytes)) file.writeBytes(bytes)
        return file
    }
}
