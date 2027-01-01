package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.operations.QueryOps.putStrings
import com.pafoid.skate.editor.operations.QueryOps.runStats
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.render.video.VideoEncoders
import com.pafoid.skate.engine.render.video.VideoPreset
import com.pafoid.skate.engine.render.video.VideoSpec
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.util.Locale
import com.pafoid.skate.engine.render.video.VideoEncoder as ReplayEncoder

object ReplayOps {
    data class Export(
        val scene: String?,
        val seconds: Float?,
        val dt: Float?,
        val input: String?,
        val scenario: String?,
        val from: Float,
        val to: Float?,
        val preset: VideoPreset,
        val width: Int,
        val height: Int,
        val fps: Int,
        val camera: ReplayVideoCamera,
        val ui: Boolean,
        val sound: Boolean,
        val out: String,
        val quality: CaptureQuality = CaptureQuality.MEDIUM,
    ) {
        fun problem(): String? = scenarioProblem() ?: when {
            !from.isFinite() || from < 0f -> "'from' must be 0 or more"
            fps !in 1..CaptureOps.MAX_FPS -> "'fps' must be from 1 to ${CaptureOps.MAX_FPS}"
            else -> sizeProblem("width", width) ?: sizeProblem("height", height)
        }

        private fun scenarioProblem(): String? {
            if (scenario == null) return null
            val stray = listOf("scene" to scene, "seconds" to seconds, "dt" to dt, "input" to input)
                .firstOrNull { it.second != null }
            return stray?.let { "Give 'scenario' or '${it.first}', not both" }
        }

        private fun sizeProblem(name: String, size: Int): String? {
            if (size in CaptureOps.MIN_SIZE..CaptureOps.MAX_SIZE && size % 2 == 0) return null
            return "'$name' must be even, from ${CaptureOps.MIN_SIZE} to ${CaptureOps.MAX_SIZE} pixels"
        }

        fun video(session: EditorSession, encoder: ReplayEncoder): VideoSpec {
            val image = CaptureOps.previewImage(session, width, height)
            return VideoSpec(
                image.width - image.width % 2,
                image.height - image.height % 2,
                fps,
                file(session.projectFile.parentFile, encoder.fileExtension),
                videoBitsPerSecond = preset.videoBitsPerSecond,
                audioBitsPerSecond = preset.audioBitsPerSecond,
            )
        }

        fun encoder(): ReplayEncoder {
            val asked = File(out).extension.lowercase().ifEmpty { null }
            VideoEncoders.create(asked)?.let { return it }
            val written = listOf(null, "avi").mapNotNull { VideoEncoders.create(it)?.fileExtension }.distinct()
            if (asked == null || written.isEmpty()) throw OpFailure("This platform has no video encoder")
            throw OpFailure("This machine writes ${written.joinToString(" or ") { ".$it" }} videos: 'out' is .$asked")
        }

        private fun file(projectDir: File, extension: String): File {
            val given = File(out).let { if (it.isAbsolute) it else File(projectDir, out) }.absoluteFile.normalize()
            if (given.isDirectory) throw OpFailure("'out' is a folder: name the .$extension file to write")
            return if (given.extension.isEmpty()) File(given.parentFile, "${given.name}.$extension") else given
        }
    }

    const val DEFAULT_SECONDS = 10f
    const val MAX_RANGE_SECONDS = 180.0

    private const val DESCRIPTION =
        "Plays a scene copy offscreen at a fixed step, records it as a replay and exports a range of it to a video " +
            "file with sound, through the game's own replay exporter. The video is H.264 with AAC sound " +
            "in an .mp4 file, or large Motion JPEG in an .avi file where the engine's FFmpeg build is missing. " +
            "Logged errors fail the call. The scene is not changed"

    private val playParams = listOf(
        OpParam(
            "scene", OpParamType.STRING, required = false,
            doc = "Scene name (default: the project's default scene)",
        ),
        OpParam(
            "seconds", OpParamType.FLOAT, required = false,
            doc = "Simulated seconds to play (default: 'to', else ${DEFAULT_SECONDS.toInt()}); " +
                "the play stops just after 'to'",
        ),
        OpParam(
            "dt", OpParamType.FLOAT, required = false,
            doc = "Seconds per simulated frame (default 1/60)",
        ),
        InputTimelines.param(InputTimelines.DOC),
        OpParam(
            "scenario", OpParamType.STRING, required = false,
            doc = "A scenario file that drives the play instead of scene, seconds, dt and input " +
                "(docs/scenarios.md); its expectations are not checked",
        ),
    )

    private val videoParams = listOf(
        OpParam(
            "from", OpParamType.FLOAT, required = false,
            doc = "In mark: the video starts at this second of the play (default 0)",
        ),
        OpParam(
            "to", OpParamType.FLOAT, required = false,
            doc = "Out mark: the video ends at this second of the play (default: the end); " +
                "at most ${MAX_RANGE_SECONDS.toInt()} s after 'from'",
        ),
        OpParam(
            "preset", OpParamType.STRING, required = false,
            doc = "share (1920 x 1080 at 30 fps), smooth (1920 x 1080 at 60 fps) or small (1280 x 720 at 30 fps); " +
                "width, height and fps override it (default share)",
        ),
        OpParam(
            "width", OpParamType.INT, required = false,
            doc = "Video width in pixels, even",
        ),
        OpParam(
            "height", OpParamType.INT, required = false,
            doc = "Video height in pixels, even; with a FIXED project aspect or viewport.setAspectPreview the video " +
                "is the largest rect of that ratio inside width x height",
        ),
        OpParam("fps", OpParamType.INT, required = false, doc = "Video frames per second"),
        OpParam(
            "camera", OpParamType.STRING, required = false,
            doc = "recorded: what the player saw; game: the camera the scene's Replay component picks for watching " +
                "replays (game, follow, orbit or free) (default recorded)",
        ),
        OpParam("ui", OpParamType.BOOL, required = false, doc = "Draw the game UI, the HUD (default false)"),
        OpParam("sound", OpParamType.BOOL, required = false, doc = "Include the game's sound (default true)"),
        CaptureQuality.param,
        OpParam(
            "out", OpParamType.PATH, required = true,
            doc = "Video file to write, relative to the project: .mp4 or .avi; without an extension it gets the best " +
                "format this machine writes; an existing file is replaced",
        ),
    )

    val export = object : Operation<Export>(
        "replay.export",
        DESCRIPTION,
        OpKind.FILE,
        playParams + videoParams,
        needsDisplay = true,
    ) {
        override fun parse(args: OpArgs): Export {
            val preset = choice(args, "preset", VideoPreset.SHARE)
            val export = Export(
                scene = args.optString("scene"),
                seconds = positive(args, "seconds"),
                dt = positive(args, "dt"),
                input = args.optString("input"),
                scenario = args.optString("scenario"),
                from = args.float("from", 0f),
                to = positive(args, "to"),
                preset = preset,
                width = args.int("width", preset.width),
                height = args.int("height", preset.height),
                fps = args.int("fps", preset.fps),
                camera = choice(args, "camera", ReplayVideoCamera.RECORDED),
                ui = args.bool("ui", false),
                sound = args.bool("sound", true),
                out = args.string("out"),
                quality = CaptureQuality.of(args.optString(CaptureQuality.NAME)),
            )
            export.problem()?.let { throw OpFailure(it) }
            return export
        }

        override fun run(session: EditorSession, args: Export): OpResult {
            val projectDir = session.projectFile.parentFile
            val take = ReplayTakes.of(session, args)
            val range = take.range(args)
            val encoder = args.encoder()
            val request = ReplayVideoRequest(
                project = session.runProject(),
                sceneName = take.scene.name,
                snapshot = ScenePlaySnapshot.capture(take.scene, session.engine.serializer),
                otherScenes = session.scenesBeside(take.scene),
                dt = take.dt,
                timeline = take.timeline,
                range = range,
                video = args.video(session, encoder),
                encoder = encoder,
                camera = args.camera,
                ui = args.ui,
                sound = args.sound,
                language = CaptureOps.gameLanguage(session, null),
                quality = args.quality,
                logTo = session.engine.logger,
            )
            request.video.file.parentFile.mkdirs()
            val progress = SteppedReplayProgress { session.engine.logger.logEngine(it) }
            val (exported, codeErrors) = CodeOps.render(session) { host, module ->
                host.exportReplay(request.copy(module = module), progress)
            }
            val outcome = exported.copy(errors = exported.errors + codeErrors)
            return OpResult.Ok(
                describe(request, outcome, take, projectDir),
                hasErrors = outcome.errors.isNotEmpty(),
            )
        }
    }

    private fun positive(args: OpArgs, name: String): Float? {
        if (args.json(name) == null) return null
        val value = args.float(name, 0f)
        if (!value.isFinite() || value <= 0f) throw OpFailure("'$name' must be a positive number")
        return value
    }

    private inline fun <reified T : Enum<T>> choice(args: OpArgs, name: String, default: T): T {
        val text = args.optString(name) ?: return default
        return enumValues<T>().firstOrNull { it.name.equals(text, ignoreCase = true) }
            ?: throw OpFailure("'$name' must be ${enumValues<T>().joinToString(" or ") { key(it) }}, not '$text'")
    }

    private fun key(value: Enum<*>) = value.name.lowercase()

    private fun describe(
        request: ReplayVideoRequest,
        outcome: ReplayVideoOutcome,
        take: ReplayTake,
        projectDir: File,
    ): JsonObject = buildJsonObject {
        put("video", QueryOps.projectPath(outcome.file.path, projectDir))
        put("bytes", outcome.file.length())
        put("format", request.encoder.fileExtension)
        put("width", request.video.width)
        put("height", request.video.height)
        put("fps", request.video.fps)
        put("frames", outcome.videoFrames)
        put("seconds", rounded(outcome.videoFrames.toDouble() / request.video.fps))
        put("from", rounded(outcome.range.start))
        put("to", rounded(outcome.range.end))
        put("camera", key(request.camera))
        put("ui", request.ui)
        put("sound", request.sound)
        putJsonObject("stats") { runStats(take.scene, outcome.run, take.dt) }
        putStrings("errors", outcome.errors)
        putStrings("warnings", outcome.warnings)
        if (take.timeline != null) putStrings("unknownActions", outcome.run.unknownActions)
    }

    private fun rounded(seconds: Double): Double = "%.3f".format(Locale.ROOT, seconds).toDouble()

    val all: List<Operation<*>> = listOf(export)
}
