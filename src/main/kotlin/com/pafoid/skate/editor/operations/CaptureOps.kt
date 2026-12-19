package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.operations.QueryOps.putStrings
import com.pafoid.skate.editor.operations.QueryOps.runStats
import com.pafoid.skate.editor.settings.fitAspect
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.render.capture.CaptureCamera
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.UiInsets
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.joml.Vector3f
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * The pixel operations (docs/design/CLI-5.md, "Pixel operations"): they render a scene copy through the session's
 * [RenderHost], so they need a display; every other operation stays headless.
 */
object CaptureOps {
    data class Capture(
        val scene: String?,
        val shots: List<Int>,
        val dt: Float,
        val view: CaptureViewSpec,
        val ui: Boolean,
        val width: Int,
        val height: Int,
        val input: String?,
        val sheet: Boolean,
        val out: String?,
        val language: String? = null,
    )

    val capture = object : Operation<Capture>(
        "scene.capture",
        "Renders still frames of a scene copy as the game draws them (game camera, game UI, no editor overlays) and writes PNGs; " +
            "the MCP tool returns the image (the contact sheet when there are several shots). Logged errors fail the call. The scene is not changed",
        OpKind.FILE,
        listOf(
            OpParam("scene", OpParamType.STRING, required = false, doc = "Scene name (default: the project's default scene)"),
            OpParam("frames", OpParamType.INT, required = false, doc = "Frames simulated before the shot (default 1; 0 is the loaded state)"),
            OpParam("at", OpParamType.STRING, required = false, doc = "Several shots in one run: comma-separated frame numbers, such as 0,60,120; overrides frames"),
            OpParam("dt", OpParamType.FLOAT, required = false, doc = "Seconds per simulated frame (default 1/60)"),
        ) + viewParams("Image") + listOf(
            OpParam("sheet", OpParamType.BOOL, required = false, doc = "Also write a contact sheet of the shots (default: when there are several)"),
            OpParam("out", OpParamType.PATH, required = false, doc = "Output folder (default Captures/capture/<scene>-<time> in the project)"),
        ),
        needsDisplay = true,
    ) {
        override fun parse(args: OpArgs): Capture {
            val shots = args.optString("at")?.let(::parseFrames)
                ?: listOf(args.int("frames", 1).also { if (it < 0) throw OpFailure("'frames' must be 0 or more") })
            if (shots.last() > MAX_FRAMES) throw OpFailure("At most $MAX_FRAMES simulated frames")
            val dt = parseDt(args)
            val (width, height) = parseSize(args)
            return Capture(
                scene = args.optString("scene"),
                shots = shots,
                dt = dt,
                view = parseView(args),
                ui = args.bool("ui", true),
                width = width,
                height = height,
                input = args.optString("input"),
                sheet = args.bool("sheet", shots.size > 1),
                out = args.optString("out"),
                language = args.optString("language"),
            )
        }

        override fun run(session: EditorSession, args: Capture): OpResult {
            val source = sourceScene(session, args.scene, args.view)
            val projectDir = session.projectFile.parentFile
            val timeline = args.input?.let { InputTimelines.load(it, projectDir) }
            val outDir = outDir(projectDir, args.out, "capture", source.name)
            val language = gameLanguage(session, args.language)
            val image = previewImage(session, args.width, args.height)
            val request = CaptureRequest(
                projectFile = session.projectFile,
                sceneName = source.name,
                snapshot = ScenePlaySnapshot.capture(source, session.engine.serializer),
                shots = args.shots,
                dt = args.dt,
                width = image.width,
                height = image.height,
                safeArea = image.safeArea,
                view = args.view,
                ui = args.ui,
                timeline = timeline,
                outDir = outDir,
                sheet = args.sheet,
                language = language,
            )
            val outcome = session.renderHost().capture(request)
            fun path(f: File) = QueryOps.projectPath(f.absolutePath, projectDir)
            val data = buildJsonObject {
                putJsonArray("shots") {
                    outcome.shots.forEach { s -> add(buildJsonObject { put("frame", s.frame); put("path", path(s.file)) }) }
                }
                put("sheet", outcome.sheet?.let { JsonPrimitive(path(it)) } ?: JsonNull)
                put("language", language)
                putJsonObject("stats") { runStats(source, outcome.run, args.dt) }
                putStrings("errors", outcome.errors)
                putStrings("warnings", outcome.warnings)
                if (timeline != null) putStrings("unknownActions", outcome.run.unknownActions)
            }
            // One image for the agent to look at: the sheet of several shots, or the shot itself.
            val shown = outcome.sheet?.let(::listOf) ?: outcome.shots.map { it.file }
            return OpResult.Ok(data, shown.map { OpAttachment(it, OpAttachment.PNG) }, hasErrors = outcome.errors.isNotEmpty())
        }
    }

    data class Record(
        val scene: String?,
        val frames: Int,
        val dt: Float,
        val fps: Int,
        val view: CaptureViewSpec,
        val ui: Boolean,
        val width: Int,
        val height: Int,
        val input: String?,
        val format: String,
        val sheet: Int,
        val keepFrames: Boolean,
        val out: String?,
        val language: String? = null,
    )

    val record = object : Operation<Record>(
        "scene.record",
        "Records a video of a scene copy, rendered offline at a fixed step (the same on any machine; no audio): a numbered PNG sequence, " +
            "a contact sheet of frames spread over the clip (the MCP tool returns it as an image) and, with ffmpeg on the PATH, an H.264 mp4; " +
            "without ffmpeg the frames and the sheet are kept and the result says why there is no mp4. Logged errors fail the call. The scene is not changed",
        OpKind.FILE,
        listOf(
            OpParam("scene", OpParamType.STRING, required = false, doc = "Scene name (default: the project's default scene)"),
            OpParam("seconds", OpParamType.FLOAT, required = false, doc = "Length in simulated seconds (default ${DEFAULT_RECORD_SECONDS.toInt()})"),
            OpParam("frames", OpParamType.INT, required = false, doc = "Length in simulated frames, instead of seconds"),
            OpParam("dt", OpParamType.FLOAT, required = false, doc = "Seconds per simulated frame (default 1/60)"),
            OpParam("fps", OpParamType.INT, required = false, doc = "Video frames per second, at most 1/dt: with dt 1/60 and fps 30 every 2nd simulated frame is rendered (default $DEFAULT_FPS)"),
        ) + viewParams("Video") + listOf(
            OpParam("format", OpParamType.STRING, required = false, doc = "mp4 (H.264 through ffmpeg from the PATH) or frames (the numbered PNG sequence only) (default mp4)"),
            OpParam("sheet", OpParamType.INT, required = false, doc = "Frames on the contact sheet, spread evenly over the clip; 0 for none (default $DEFAULT_SHEET_FRAMES)"),
            OpParam("keepFrames", OpParamType.BOOL, required = false, doc = "Keep the PNG sequence next to the mp4 (default false; always kept when there is no mp4)"),
            OpParam("out", OpParamType.PATH, required = false, doc = "Output folder (default Captures/record/<scene>-<time> in the project)"),
        ),
        needsDisplay = true,
    ) {
        override fun parse(args: OpArgs): Record {
            val dt = parseDt(args)
            val frames = args.json("frames")?.let {
                if (args.json("seconds") != null) throw OpFailure("Give 'seconds' or 'frames', not both")
                args.int("frames", 0).also { n -> if (n < 1) throw OpFailure("'frames' must be 1 or more") }
            } ?: args.float("seconds", DEFAULT_RECORD_SECONDS).let { seconds ->
                if (!seconds.isFinite() || seconds <= 0f) throw OpFailure("'seconds' must be a positive number")
                maxOf(1, Math.round(seconds / dt))
            }
            if (frames > MAX_FRAMES) throw OpFailure("At most $MAX_FRAMES simulated frames (${"%.0f".format(MAX_FRAMES * dt)} s at this dt)")
            val fps = args.int("fps", DEFAULT_FPS).also {
                if (it < 1 || it > MAX_FPS) throw OpFailure("'fps' must be from 1 to $MAX_FPS")
                if (it * dt > 1f + FPS_TOLERANCE) throw OpFailure("'fps' $it is above the simulation rate (1/dt = ${"%.0f".format(1f / dt)}): lower 'fps' or 'dt'")
            }
            val format = (args.optString("format") ?: FORMAT_MP4).lowercase().also {
                if (it != FORMAT_MP4 && it != FORMAT_FRAMES) throw OpFailure("'format' must be $FORMAT_MP4 or $FORMAT_FRAMES, not '$it'")
            }
            val sheet = args.int("sheet", DEFAULT_SHEET_FRAMES).also { if (it < 0 || it > MAX_SHOTS) throw OpFailure("'sheet' must be from 0 to $MAX_SHOTS frames") }
            val (width, height) = parseSize(args)
            return Record(
                scene = args.optString("scene"),
                frames = frames,
                dt = dt,
                fps = fps,
                view = parseView(args),
                ui = args.bool("ui", true),
                width = width,
                height = height,
                input = args.optString("input"),
                format = format,
                sheet = sheet,
                keepFrames = args.bool("keepFrames", false),
                out = args.optString("out"),
                language = args.optString("language"),
            )
        }

        override fun run(session: EditorSession, args: Record): OpResult {
            val source = sourceScene(session, args.scene, args.view)
            val projectDir = session.projectFile.parentFile
            val timeline = args.input?.let { InputTimelines.load(it, projectDir) }
            val outDir = outDir(projectDir, args.out, "record", source.name)
            val framesDir = File(outDir, FRAMES_DIR)
            val language = gameLanguage(session, args.language)
            val shots = videoFrames(args.frames, args.dt, args.fps)
            val sheetShots = sheetFrames(shots, args.sheet)
            val image = previewImage(session, args.width, args.height)
            val outcome = session.renderHost().capture(
                CaptureRequest(
                    projectFile = session.projectFile,
                    sceneName = source.name,
                    snapshot = ScenePlaySnapshot.capture(source, session.engine.serializer),
                    shots = shots,
                    dt = args.dt,
                    width = image.width,
                    height = image.height,
                    safeArea = image.safeArea,
                    view = args.view,
                    ui = args.ui,
                    timeline = timeline,
                    outDir = outDir,
                    sheet = sheetShots.isNotEmpty(),
                    framesDir = framesDir,
                    sequence = true,
                    sheetShots = sheetShots.ifEmpty { null },
                    language = language,
                ),
            )
            var video: File? = null
            var videoNote: String? = null
            if (args.format == FORMAT_MP4) {
                val encoder = session.videoEncoder
                videoNote = encoder.unavailable()
                if (videoNote == null) {
                    val file = File(outDir, VIDEO_FILE)
                    try {
                        encoder.encode(framesDir, CaptureRequest.SEQUENCE_PATTERN, args.fps, file)
                        video = file
                    } catch (e: OpFailure) {
                        videoNote = e.message
                    }
                }
            }
            val keptFrames = video == null || args.keepFrames
            if (!keptFrames) framesDir.deleteRecursively()
            fun path(f: File) = QueryOps.projectPath(f.absolutePath, projectDir)
            val data = buildJsonObject {
                put("video", video?.let { JsonPrimitive(path(it)) } ?: JsonNull)
                if (videoNote != null) put("videoNote", "$videoNote; the PNG frames were kept")
                if (keptFrames) {
                    putJsonObject("frames") {
                        put("folder", path(framesDir))
                        put("pattern", CaptureRequest.SEQUENCE_PATTERN)
                        put("count", outcome.shots.size)
                    }
                } else {
                    put("frames", JsonNull)
                }
                put("fps", args.fps)
                put("seconds", outcome.shots.size.toDouble() / args.fps)
                put("sheet", outcome.sheet?.let { JsonPrimitive(path(it)) } ?: JsonNull)
                put("language", language)
                putJsonObject("stats") { runStats(source, outcome.run, args.dt) }
                putStrings("errors", outcome.errors)
                putStrings("warnings", outcome.warnings)
                if (timeline != null) putStrings("unknownActions", outcome.run.unknownActions)
            }
            val attachments = listOfNotNull(outcome.sheet).map { OpAttachment(it, OpAttachment.PNG) }
            return OpResult.Ok(data, attachments, hasErrors = outcome.errors.isNotEmpty())
        }
    }

    const val DEFAULT_WIDTH = 1280
    const val DEFAULT_HEIGHT = 720
    const val MIN_SIZE = 16
    const val MAX_SIZE = 7680
    const val MAX_SHOTS = 64
    const val MAX_FRAMES = 36_000

    const val DEFAULT_RECORD_SECONDS = 10f
    const val DEFAULT_FPS = 30
    const val MAX_FPS = 240
    const val DEFAULT_SHEET_FRAMES = 12
    const val FORMAT_MP4 = "mp4"
    const val FORMAT_FRAMES = "frames"
    const val FRAMES_DIR = "frames"
    const val VIDEO_FILE = "video.mp4"

    /** fps x dt may exceed 1 by float rounding (60 x 1/60f). */
    private const val FPS_TOLERANCE = 1e-4f

    val all: List<Operation<*>> = listOf(capture, record)

    /**
     * The simulated frames a recording renders: video frame k shows the simulated frame closest to k / [fps] seconds,
     * from 0 (the loaded state) to [frames]. [fps] is at most 1 / [dt], so the frames are distinct.
     */
    fun videoFrames(frames: Int, dt: Float, fps: Int): List<Int> {
        require(frames >= 0 && dt > 0f && fps > 0) { "frames $frames, dt $dt, fps $fps" }
        val step = maxOf(1.0, 1.0 / (fps.toDouble() * dt))
        return generateSequence(0) { it + 1 }.map { k -> Math.round(k * step).toInt() }.takeWhile { it <= frames }.toList()
    }

    /** [count] of [shots] spread evenly from the first to the last (all of them when there are fewer). */
    fun sheetFrames(shots: List<Int>, count: Int): List<Int> {
        if (count <= 0 || shots.isEmpty()) return emptyList()
        if (count >= shots.size) return shots
        if (count == 1) return listOf(shots[shots.size / 2])
        return (0 until count).map { i -> shots[Math.round(i * (shots.size - 1).toDouble() / (count - 1)).toInt()] }.distinct()
    }

    data class PreviewImage(val width: Int, val height: Int, val safeArea: UiInsets)

    /**
     * The image a capture of [width] x [height] renders under the session's aspect preview (viewport.setAspectPreview):
     * the largest rect of the previewed ratio inside it, with the simulated notch.
     */
    fun previewImage(session: EditorSession, width: Int, height: Int): PreviewImage {
        val preview = session.viewport.viewportAspect
        val (w, h) = fitAspect(width, height, preview.aspect(session.project.display.lockedAspect))
        return PreviewImage(w, h, preview.safeArea(w, h))
    }

    private fun viewParams(subject: String) = listOf(
        OpParam("camera", OpParamType.ENTITY, required = false, doc = "Draw from this entity's camera component instead of the game camera"),
        OpParam("view", OpParamType.STRING, required = false, doc = "Draw from a free camera at x,y,z; aim it with lookAt or yaw and pitch"),
        OpParam("lookAt", OpParamType.ENTITY, required = false, doc = "With view: the entity the free camera looks at"),
        OpParam("yaw", OpParamType.FLOAT, required = false, doc = "With view: degrees, 0 looks along -Z, growing toward +X (default 0)"),
        OpParam("pitch", OpParamType.FLOAT, required = false, doc = "With view: degrees, above 0 looks down (default 0)"),
        OpParam("fov", OpParamType.FLOAT, required = false, doc = "With view: vertical field of view in degrees (default ${CaptureCamera.Free.DEFAULT_FOV.toInt()})"),
        OpParam("ui", OpParamType.BOOL, required = false, doc = "Draw the game UI (default true)"),
        OpParam("width", OpParamType.INT, required = false, doc = "$subject width in pixels (default $DEFAULT_WIDTH)"),
        OpParam(
            "height", OpParamType.INT, required = false,
            doc = "$subject height in pixels (default $DEFAULT_HEIGHT); with a FIXED project aspect or " +
                "viewport.setAspectPreview the image is the largest rect of that ratio inside width x height",
        ),
        OpParam("input", OpParamType.STRING, required = false, doc = InputTimelines.DOC),
        OpParam(
            "language", OpParamType.STRING, required = false,
            doc = "Locale of the game UI text, one of the project's supported languages, e.g. fr " +
                "(default: the game language editor Play shows, project.setGameLanguage)",
        ),
    )

    /**
     * [requested] checked against the project's supported languages, or the game language editor Play starts in:
     * the project's game.settings.json, as the editor attaches it.
     */
    fun gameLanguage(session: EditorSession, requested: String?): String {
        val supported = session.project.supportedLanguages
        if (requested != null) {
            if (supported.isNotEmpty() && requested !in supported) {
                val languages = supported.joinToString()
                throw OpFailure("'language' must be one of the project's languages ($languages), not '$requested'")
            }
            return requested
        }
        val settings = session.engine.gameLocale.store?.settings
            ?: GameSettingsStore(gameSettingsFileIn(session.project.getProjectDirectory()), session.engine.logger)
                .settings
        return settings.locale
    }

    private fun parseDt(args: OpArgs): Float =
        args.float("dt", QueryOps.DEFAULT_DT).also { if (!it.isFinite() || it <= 0f) throw OpFailure("'dt' must be a positive number") }

    private fun parseSize(args: OpArgs): Pair<Int, Int> =
        args.int("width", DEFAULT_WIDTH).also { checkSize("width", it) } to args.int("height", DEFAULT_HEIGHT).also { checkSize("height", it) }

    /** The scene to play; the view's entity paths are checked on it, so a typo fails before a window opens. */
    private fun sourceScene(session: EditorSession, name: String?, view: CaptureViewSpec): Scene {
        val source = name?.let(session::scene) ?: QueryOps.defaultScene(session)
        when (view) {
            is CaptureViewSpec.Camera -> session.entity(source, view.path)
            is CaptureViewSpec.LookAt -> session.entity(source, view.target)
            else -> Unit
        }
        return source
    }

    private fun outDir(projectDir: File, out: String?, operation: String, scene: String): File =
        out?.let { File(it).let { f -> if (f.isAbsolute) f else File(projectDir, it) } } ?: defaultOutDir(projectDir, operation, scene)

    /** `0,60,120`: sorted, distinct, each 0 or more. */
    fun parseFrames(text: String): List<Int> {
        val frames = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }.map {
            it.toIntOrNull()?.takeIf { n -> n >= 0 } ?: throw OpFailure("'at' takes frame numbers 0 or more, not '$it'")
        }.distinct().sorted()
        if (frames.isEmpty()) throw OpFailure("'at' needs at least one frame number")
        if (frames.size > MAX_SHOTS) throw OpFailure("At most $MAX_SHOTS shots in one capture")
        return frames
    }

    /** `x,y,z`. */
    fun parseVector(name: String, text: String): Vector3f {
        val parts = text.split(',').map { it.trim().toFloatOrNull()?.takeIf { v -> v.isFinite() } }
        if (parts.size != 3 || parts.any { it == null }) throw OpFailure("'$name' must be x,y,z, not '$text'")
        return Vector3f(parts[0]!!, parts[1]!!, parts[2]!!)
    }

    private fun parseView(args: OpArgs): CaptureViewSpec = ViewKeys(
        camera = args.optString("camera"),
        position = args.optString("view")?.let { parseVector("view", it) },
        lookAt = args.optString("lookAt"),
        yaw = args.json("yaw")?.let { args.float("yaw", 0f) },
        pitch = args.json("pitch")?.let { args.float("pitch", 0f) },
        fov = args.json("fov")?.let { args.float("fov", CaptureCamera.Free.DEFAULT_FOV) },
    ).spec()

    /**
     * The view options: `camera` (an entity path), or a free camera at [position] (`view`) aimed by [lookAt] (an
     * entity path) or [yaw]/[pitch], with [fov]; none of them is the game camera. Shared by the capture options and
     * `expect.images` (CLI-30).
     */
    data class ViewKeys(
        val camera: String? = null,
        val position: Vector3f? = null,
        val lookAt: String? = null,
        val yaw: Float? = null,
        val pitch: Float? = null,
        val fov: Float? = null,
    ) {
        /** The view these options name; a bad combination throws [OpFailure] naming the keys. */
        fun spec(): CaptureViewSpec {
            if (camera != null && position != null) throw OpFailure("Give 'camera' or 'view', not both")
            return if (position == null) fixed() else free(position)
        }

        private fun fixed(): CaptureViewSpec {
            val stray = listOf("lookAt" to lookAt, "yaw" to yaw, "pitch" to pitch, "fov" to fov)
                .firstOrNull { it.second != null }
            if (stray != null) throw OpFailure("'${stray.first}' needs 'view' (the free camera's position)")
            return camera?.let(CaptureViewSpec::Camera) ?: CaptureViewSpec.Game
        }

        private fun free(position: Vector3f): CaptureViewSpec {
            val angle = fov ?: CaptureCamera.Free.DEFAULT_FOV
            if (angle <= 0f || angle >= 180f) throw OpFailure("'fov' must be between 0 and 180 degrees")
            if (lookAt != null && (yaw != null || pitch != null)) {
                throw OpFailure("Give 'lookAt' or 'yaw'/'pitch', not both")
            }
            return lookAt?.let { CaptureViewSpec.LookAt(position, it, angle) }
                ?: CaptureViewSpec.Free(position, yaw ?: 0f, pitch ?: 0f, angle)
        }
    }

    private fun checkSize(name: String, value: Int) {
        if (value < MIN_SIZE || value > MAX_SIZE) throw OpFailure("'$name' must be from $MIN_SIZE to $MAX_SIZE pixels")
    }

    private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

    /** `Captures/<operation>/<scene>-<yyyyMMdd-HHmmss>` in the project, with `-2`, `-3`... when it exists already. */
    fun defaultOutDir(projectDir: File, operation: String, scene: String, now: LocalDateTime = LocalDateTime.now()): File {
        val base = File(projectDir, "$CAPTURES_DIR/$operation/${safeName(scene)}-${now.format(STAMP)}")
        return generateSequence(1) { it + 1 }.map { if (it == 1) base else File(base.path + "-$it") }.first { !it.exists() }
    }

    const val CAPTURES_DIR = "Captures"

    internal fun safeName(name: String) = name.replace(Regex("""[^A-Za-z0-9._-]"""), "_").ifEmpty { "scene" }
}
