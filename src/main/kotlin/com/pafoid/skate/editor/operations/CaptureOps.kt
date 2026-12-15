package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.operations.QueryOps.putStrings
import com.pafoid.skate.editor.operations.QueryOps.runStats
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.render.capture.CaptureCamera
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
            OpParam("camera", OpParamType.ENTITY, required = false, doc = "Draw from this entity's camera component instead of the game camera"),
            OpParam("view", OpParamType.STRING, required = false, doc = "Draw from a free camera at x,y,z; aim it with lookAt or yaw and pitch"),
            OpParam("lookAt", OpParamType.ENTITY, required = false, doc = "With view: the entity the free camera looks at"),
            OpParam("yaw", OpParamType.FLOAT, required = false, doc = "With view: degrees, 0 looks along -Z, growing toward +X (default 0)"),
            OpParam("pitch", OpParamType.FLOAT, required = false, doc = "With view: degrees, above 0 looks down (default 0)"),
            OpParam("fov", OpParamType.FLOAT, required = false, doc = "With view: vertical field of view in degrees (default ${CaptureCamera.Free.DEFAULT_FOV.toInt()})"),
            OpParam("ui", OpParamType.BOOL, required = false, doc = "Draw the game UI (default true)"),
            OpParam("width", OpParamType.INT, required = false, doc = "Image width in pixels (default $DEFAULT_WIDTH)"),
            OpParam("height", OpParamType.INT, required = false, doc = "Image height in pixels (default $DEFAULT_HEIGHT)"),
            OpParam("input", OpParamType.STRING, required = false, doc = InputTimelines.DOC),
            OpParam("sheet", OpParamType.BOOL, required = false, doc = "Also write a contact sheet of the shots (default: when there are several)"),
            OpParam("out", OpParamType.PATH, required = false, doc = "Output folder (default Captures/capture/<scene>-<time> in the project)"),
        ),
        needsDisplay = true,
    ) {
        override fun parse(args: OpArgs): Capture {
            val shots = args.optString("at")?.let(::parseFrames)
                ?: listOf(args.int("frames", 1).also { if (it < 0) throw OpFailure("'frames' must be 0 or more") })
            if (shots.last() > MAX_FRAMES) throw OpFailure("At most $MAX_FRAMES simulated frames")
            val dt = args.float("dt", QueryOps.DEFAULT_DT).also { if (it <= 0f) throw OpFailure("'dt' must be a positive number") }
            val width = args.int("width", DEFAULT_WIDTH).also { checkSize("width", it) }
            val height = args.int("height", DEFAULT_HEIGHT).also { checkSize("height", it) }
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
            )
        }

        override fun run(session: EditorSession, args: Capture): OpResult {
            val source = args.scene?.let(session::scene) ?: QueryOps.defaultScene(session)
            // Paths are checked on the session's scene: a typo fails before a window opens.
            when (val view = args.view) {
                is CaptureViewSpec.Camera -> session.entity(source, view.path)
                is CaptureViewSpec.LookAt -> session.entity(source, view.target)
                else -> Unit
            }
            val projectDir = session.projectFile.parentFile
            val timeline = args.input?.let { InputTimelines.load(it, projectDir) }
            val outDir = args.out?.let { File(it).let { f -> if (f.isAbsolute) f else File(projectDir, it) } }
                ?: defaultOutDir(projectDir, "capture", source.name)
            val request = CaptureRequest(
                projectFile = session.projectFile,
                sceneName = source.name,
                snapshot = ScenePlaySnapshot.capture(source, session.engine.serializer),
                shots = args.shots,
                dt = args.dt,
                width = args.width,
                height = args.height,
                view = args.view,
                ui = args.ui,
                timeline = timeline,
                outDir = outDir,
                sheet = args.sheet,
            )
            val outcome = session.renderHost().capture(request)
            fun path(f: File) = QueryOps.projectPath(f.absolutePath, projectDir)
            val data = buildJsonObject {
                putJsonArray("shots") {
                    outcome.shots.forEach { s -> add(buildJsonObject { put("frame", s.frame); put("path", path(s.file)) }) }
                }
                put("sheet", outcome.sheet?.let { JsonPrimitive(path(it)) } ?: JsonNull)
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

    const val DEFAULT_WIDTH = 1280
    const val DEFAULT_HEIGHT = 720
    const val MIN_SIZE = 16
    const val MAX_SIZE = 7680
    const val MAX_SHOTS = 64
    const val MAX_FRAMES = 36_000

    val all: List<Operation<*>> = listOf(capture)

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

    private fun parseView(args: OpArgs): CaptureViewSpec {
        val camera = args.optString("camera")
        val position = args.optString("view")?.let { parseVector("view", it) }
        val lookAt = args.optString("lookAt")
        val aimed = listOf("yaw", "pitch", "fov").filter { args.json(it) != null }
        if (camera != null && position != null) throw OpFailure("Give 'camera' or 'view', not both")
        if (position == null) {
            (listOfNotNull(lookAt?.let { "lookAt" }) + aimed).firstOrNull()?.let { throw OpFailure("'$it' needs 'view' (the free camera's position)") }
            return camera?.let(CaptureViewSpec::Camera) ?: CaptureViewSpec.Game
        }
        val fov = args.float("fov", CaptureCamera.Free.DEFAULT_FOV).also { if (it <= 0f || it >= 180f) throw OpFailure("'fov' must be between 0 and 180 degrees") }
        if (lookAt != null) {
            if ("yaw" in aimed || "pitch" in aimed) throw OpFailure("Give 'lookAt' or 'yaw'/'pitch', not both")
            return CaptureViewSpec.LookAt(position, lookAt, fov)
        }
        return CaptureViewSpec.Free(position, args.float("yaw", 0f), args.float("pitch", 0f), fov)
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

    private fun safeName(name: String) = name.replace(Regex("""[^A-Za-z0-9._-]"""), "_").ifEmpty { "scene" }
}
