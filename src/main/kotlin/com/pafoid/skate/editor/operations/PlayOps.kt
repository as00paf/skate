package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.operations.QueryOps.putStrings
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.input.TimelineAt
import com.pafoid.skate.engine.launcher.GameAutomationConfig
import com.pafoid.skate.engine.utils.ExportOptions
import com.pafoid.skate.engine.utils.ExportTarget
import com.pafoid.skate.engine.utils.GameLauncher
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File

/**
 * `project.play` (docs/design/CLI-5.md, "project.play"): the real game, in a window and in real time, as a child
 * process through the session's [GamePlayer]. It shows what the scene operations cannot: scene changes, menus, the
 * real frame loop, audio, saves and the exported game's code path.
 */
object PlayOps {
    data class Play(
        val scene: String?,
        val seconds: Double,
        val hidden: Boolean,
        val width: Int?,
        val height: Int?,
        val input: String?,
        val shots: List<Double>,
        val record: Boolean,
        val fps: Int,
        val sheet: Int,
        val keepFrames: Boolean,
        val build: String?,
        val out: String?,
        val track: List<String> = emptyList(),
    )

    val play = object : Operation<Play>(
        "project.play",
        "Plays the real game in a window, in real time, as a child process (a crash or a hang never takes the tool down): " +
            "exports the project (as saved on disk) or plays an exported build, presses input actions from a timeline in seconds, " +
            "takes screenshots and a contact sheet (the MCP tool returns it as an image), records an mp4 with ffmpeg on the PATH, " +
            "and reports the exit (ok, crash with its stack, timeout), logged errors and warnings, the frame rate " +
            "and the end position of tracked entities. A crash, a timeout " +
            "or a logged error fails the call. " +
            "The game saves in Saves/ of the output folder, never the player's save folder",
        OpKind.FILE,
        listOf(
            OpParam("scene", OpParamType.STRING, required = false, doc = "Start scene name (default: the project's default scene)"),
            OpParam("seconds", OpParamType.FLOAT, required = false, doc = "Play time in seconds, at most ${MAX_SECONDS.toInt()} (default ${DEFAULT_SECONDS.toInt()})"),
            OpParam("window", OpParamType.STRING, required = false, doc = "visible or hidden (a hidden window still renders; for a shared desktop) (default visible)"),
            OpParam("width", OpParamType.INT, required = false, doc = "Window width in pixels (default: the project's resolution)"),
            OpParam("height", OpParamType.INT, required = false, doc = "Window height in pixels (default: the project's resolution)"),
            OpParam("input", OpParamType.STRING, required = false, doc = INPUT_DOC),
            OpParam("shotAt", OpParamType.STRING, required = false, doc = "Screenshots at these times in seconds since the window showed, comma-separated, such as 2.5,10"),
            OpParam("shotEvery", OpParamType.FLOAT, required = false, doc = "A screenshot every N seconds until the end"),
            OpParam("record", OpParamType.BOOL, required = false, doc = "Record the session at the window size: an H.264 mp4 with ffmpeg on the PATH, else the JPEG frames (no audio) (default false)"),
            OpParam("fps", OpParamType.INT, required = false, doc = "With record: video frames per second, at most $MAX_RECORD_FPS (default $MAX_RECORD_FPS)"),
            OpParam("sheet", OpParamType.INT, required = false, doc = "Contact sheet: every screenshot, or with record and no screenshots this many frames spread over the session; 0 for none (default $DEFAULT_SHEET)"),
            OpParam("keepFrames", OpParamType.BOOL, required = false, doc = "With record: keep the JPEG frames next to the mp4 (default false; always kept when there is no mp4)"),
            OpParam("build", OpParamType.PATH, required = false, doc = "Play this exported build (a folder, a .jar or an .exe) instead of exporting the project"),
            OpParam("out", OpParamType.PATH, required = false, doc = "Output folder (default Captures/play/<scene>-<time> in the project)"),
            OpParam("track", OpParamType.STRING, required = false, doc = TRACK_DOC),
        ),
        needsDisplay = true,
    ) {
        override fun parse(args: OpArgs): Play {
            val seconds = args.float("seconds", DEFAULT_SECONDS.toFloat()).toDouble().also {
                if (!it.isFinite() || it <= 0 || it > MAX_SECONDS) throw OpFailure("'seconds' must be more than 0 and at most ${MAX_SECONDS.toInt()}")
            }
            val hidden = when (val window = (args.optString("window") ?: "visible").lowercase()) {
                "visible" -> false
                "hidden" -> true
                else -> throw OpFailure("'window' must be visible or hidden, not '$window'")
            }
            val width = args.json("width")?.let { args.int("width", 0).also { checkSize("width", it) } }
            val height = args.json("height")?.let { args.int("height", 0).also { checkSize("height", it) } }
            if ((width == null) != (height == null)) throw OpFailure("Give 'width' and 'height' together")
            val every = args.json("shotEvery")?.let {
                args.float("shotEvery", 0f).toDouble().also { s -> if (!s.isFinite() || s <= 0) throw OpFailure("'shotEvery' must be a positive number of seconds") }
            }
            val at = args.optString("shotAt")?.let { PlayCaptures.parseTimes("shotAt", it) }.orEmpty()
            val shots = PlayCaptures.shotTimes(at, every, seconds)
            if (shots.size > CaptureOps.MAX_SHOTS) throw OpFailure("At most ${CaptureOps.MAX_SHOTS} screenshots in one session")
            val fps = args.int("fps", MAX_RECORD_FPS).also { if (it < 1 || it > MAX_RECORD_FPS) throw OpFailure("'fps' must be from 1 to $MAX_RECORD_FPS") }
            val sheet = args.int("sheet", DEFAULT_SHEET).also { if (it < 0 || it > CaptureOps.MAX_SHOTS) throw OpFailure("'sheet' must be from 0 to ${CaptureOps.MAX_SHOTS}") }
            return Play(
                scene = args.optString("scene"),
                seconds = seconds,
                hidden = hidden,
                width = width,
                height = height,
                input = args.optString("input"),
                shots = shots,
                record = args.bool("record", false),
                fps = fps,
                sheet = sheet,
                keepFrames = args.bool("keepFrames", false),
                build = args.optString("build"),
                out = args.optString("out"),
                track = args.optString("track")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }
                    ?.distinct().orEmpty(),
            )
        }

        override fun run(session: EditorSession, args: Play): OpResult {
            val projectDir = session.projectFile.parentFile
            val source = args.scene?.let(session::scene) ?: QueryOps.defaultScene(session)
            val scene = source.name
            // An exported build may hold other scenes than the session: only the project's own are checked up front.
            if (args.build == null) args.track.forEach { session.entity(source, it) }
            val timeline = args.input?.let { InputTimelines.load(it, projectDir) }?.also(::checkSeconds)
            val unknownActions = timeline?.let { t -> session.engine.systemManager.getSystem<InputSystem>()?.let { t.unknownActions(it.actionMap) } }.orEmpty()
            val player = session.gamePlayer ?: throw OpFailure("project.play is not available in this session: run it from the skate CLI or the MCP server")

            val warnings = ArrayList<String>()
            val launch = if (args.build != null) {
                GameBuilds.launch(resolve(args.build, projectDir))
            } else {
                if (session.hasChanges) warnings += "The session has unsaved changes; the game plays the project as saved on disk (run project.save first)"
                GameBuilds.launch(exportForPlay(session, projectDir))
            }

            val outDir = args.out?.let { resolve(it, projectDir) } ?: CaptureOps.defaultOutDir(projectDir, "play", scene)
            outDir.mkdirs()
            val logFile = File(outDir, LOG_FILE).apply { delete() }
            val frameTimesFile = File(outDir, FRAME_TIMES_FILE).apply { delete() }
            val trackFile = File(outDir, TRACK_FILE).apply { delete() }
            // The game saves under the output folder, not in the player's save folder; each run starts with none.
            val savesDir = RunSaves.playDir(outDir).apply { deleteRecursively() }
            val automationFile = File(outDir, AUTOMATION_FILE)
            automationFile.writeText(
                GameAutomationConfig(
                    args.seconds, args.scene?.let { scene }, args.hidden, args.width, args.height, timeline,
                    logFile, frameTimesFile, args.track, trackFile.takeIf { args.track.isNotEmpty() }, savesDir,
                ).toJson(),
            )
            val captures = args.shots.isNotEmpty() || args.record
            val environment = mapOf(GameAutomationConfig.ENV to automationFile.absolutePath) +
                (if (captures) PlayAutomation.captureEnvironment(outDir, args.shots, if (args.record) args.fps else 0) else emptyMap())
            val stdout = File(outDir, STDOUT_FILE)
            val stderr = File(outDir, STDERR_FILE)
            val started = System.currentTimeMillis()
            val end = player.play(
                PlayRequest(launch, environment, args.seconds + STARTUP_GRACE_SECONDS, stdout, stderr, logFile, args.seconds + NO_AUTOMATION_GRACE_SECONDS),
            )

            val automationRead = logFile.isFile
            val entries = if (automationRead) PlayLogs.parse(logFile.readText()) else emptyList()
            val errText = stderr.takeIf { it.isFile }?.readText().orEmpty()
            val (errors, logWarnings) = if (automationRead) {
                entries.filter { it.level == "ERROR" && !it.isCrash }.map { "${it.source}: ${it.message}" } to
                    entries.filter { it.level == "WARN" }.map { "${it.source}: ${it.message}" }
            } else {
                PlayLogs.stderrMessages(errText)
            }
            warnings += logWarnings
            if (!automationRead) {
                warnings += "This game build does not read automation files (built before the player supported them): " +
                    "it was stopped after about ${args.seconds.toInt()} s" +
                    (if (timeline != null) ", the input timeline was not played" else "") +
                    (if (args.track.isNotEmpty()) ", no entity was tracked" else "") +
                    (if (args.scene != null || args.width != null || args.hidden) ", the scene, window and size options were not applied" else "") +
                    "; re-export it (or play without --build)"
            }
            val crashed = (!end.timedOut && end.exitCode != 0) || entries.any { it.isCrash }
            val exit = when {
                crashed -> "crash"
                end.timedOut && automationRead -> "timeout"
                else -> "ok"
            }
            val tracked = if (args.track.isEmpty()) null else PlayTracks.read(trackFile, args.track)
            if (tracked != null && tracked.seconds == null && automationRead) {
                warnings += "The game reported no tracked positions: it ended before ${args.seconds.toInt()} s of play" +
                    " or was exported before project.play could track entities (re-export it, or play without --build)"
            }
            val crash = if (crashed) PlayLogs.crashReport(end.exitCode, entries, errText, GameBuilds.hsErrFile(launch.workDir, started)) else null
            val frameMs = frameTimesFile.takeIf { it.isFile }?.let { PlayLogs.frameTimes(it.readText()) }.orEmpty()

            val shots = args.shots.map { t -> t to PlayAutomation.shotFile(outDir, t) }
            val taken = shots.filter { it.second.isFile }
            val missed = shots.filterNot { it.second.isFile }.map { it.first }

            var video: File? = null
            var videoNote: String? = null
            val framesDir = PlayAutomation.framesDir(outDir)
            val videoFrames = if (args.record) PlayCaptures.videoFrames(framesDir) else emptyList()
            if (args.record) {
                if (videoFrames.isEmpty()) {
                    videoNote = "The game wrote no video frames"
                } else {
                    videoNote = session.videoEncoder.unavailable()
                    if (videoNote == null) {
                        val sequence = File(outDir, SEQUENCE_DIR)
                        try {
                            PlayCaptures.writeSequence(videoFrames, args.fps, sequence)
                            val file = File(outDir, CaptureOps.VIDEO_FILE)
                            session.videoEncoder.encode(sequence, PlayCaptures.SEQUENCE_PATTERN, args.fps, file)
                            video = file
                        } catch (e: OpFailure) {
                            videoNote = e.message
                        } finally {
                            sequence.deleteRecursively()
                        }
                    }
                }
            }
            val keptFrames = args.record && videoFrames.isNotEmpty() && (video == null || args.keepFrames)
            if (args.record && !keptFrames) framesDir.deleteRecursively()

            val cells = when {
                args.sheet == 0 -> emptyList()
                taken.isNotEmpty() -> if (taken.size > 1) taken.map { (t, f) -> SheetCell(f, PlayCaptures.label(t)) } else emptyList()
                else -> PlayCaptures.spread(videoFrames, args.sheet).map { (ms, f) -> SheetCell(f, PlayCaptures.label(ms / 1000.0)) }
            }
            val sheet = File(outDir, SHEET_FILE).takeIf { cells.isNotEmpty() && player.writeSheet(cells, it) }

            fun path(f: File) = QueryOps.projectPath(f.absolutePath, projectDir)
            val data = buildJsonObject {
                put("exit", exit)
                put("exitCode", end.exitCode?.let(::JsonPrimitive) ?: JsonNull)
                put("crash", crash?.let(::JsonPrimitive) ?: JsonNull)
                putStrings("errors", errors)
                putStrings("warnings", warnings)
                val fps = PlayLogs.fps(frameMs)
                if (fps == null) put("fps", JsonNull) else putJsonObject("fps") { put("avg", fps.first); put("low1", fps.second) }
                put("frames", frameMs.size)
                put("seconds", Math.round(end.wallSeconds * 10) / 10.0)
                putJsonArray("shots") { taken.forEach { (t, f) -> add(buildJsonObject { put("t", t); put("path", path(f)) }) } }
                if (missed.isNotEmpty()) putJsonArray("missedShots") { missed.forEach { add(JsonPrimitive(it)) } }
                put("sheet", sheet?.let { JsonPrimitive(path(it)) } ?: JsonNull)
                if (args.record) {
                    put("video", video?.let { JsonPrimitive(path(it)) } ?: JsonNull)
                    if (videoNote != null) put("videoNote", if (keptFrames) "$videoNote; the JPEG frames were kept" else videoNote)
                    if (keptFrames) putJsonObject("videoFrames") { put("folder", path(framesDir)); put("count", videoFrames.size) }
                }
                putJsonObject("logs") {
                    put("log", if (automationRead) JsonPrimitive(path(logFile)) else JsonNull)
                    put("stdout", path(stdout))
                    put("stderr", path(stderr))
                }
                put("build", path(launch.build))
                put("automationRead", automationRead)
                if (timeline != null) putStrings("unknownActions", unknownActions)
                if (tracked != null) {
                    put("trackedAt", tracked.seconds?.let { JsonPrimitive(Math.round(it * 1000) / 1000.0) } ?: JsonNull)
                    putJsonObject("tracked") { tracked.positions.forEach { (path, p) -> put(path, p) } }
                }
            }
            val shown = sheet?.let(::listOf) ?: taken.map { it.second }.take(1)
            return OpResult.Ok(data, shown.map { OpAttachment(it, OpAttachment.PNG) }, hasErrors = exit != "ok" || errors.isNotEmpty())
        }
    }

    /** Exports the project as saved on disk (not saved first: playing never writes the project) to `.skate/play/build`. */
    private fun exportForPlay(session: EditorSession, projectDir: File): File {
        val options = ExportOptions(
            target = hostTarget(),
            compress = false,
            outputDir = File(projectDir, PLAY_BUILD_DIR).path,
            launcher = GameLauncher.JAR,
            embedPack = false,
        )
        val result = ExportOps.export.run(session, ExportOps.Export(options, save = false)) as? OpResult.Ok
            ?: throw OpFailure("The export for project.play failed")
        return File(result.data.jsonObject["outputDir"]!!.jsonPrimitive.contentOrNull ?: options.outputDir!!)
    }

    /** The desktop target of the machine the tool runs on. */
    fun hostTarget(os: String = System.getProperty("os.name").orEmpty()): ExportTarget = when {
        os.startsWith("Windows", ignoreCase = true) -> ExportTarget.WINDOWS
        os.startsWith("Mac", ignoreCase = true) -> ExportTarget.MACOS
        else -> ExportTarget.LINUX
    }

    /** The game runs in real time: frame keys mean nothing there. */
    private fun checkSeconds(timeline: InputTimeline) {
        val i = timeline.events.indexOfFirst { it.at is TimelineAt.Frame }
        if (i >= 0) throw OpFailure("Input timeline event ${i + 1}: project.play plays in real time, so events take 't' (seconds), not 'frame'")
    }

    private fun resolve(path: String, projectDir: File): File =
        File(path).let { if (it.isAbsolute || it.exists()) it else File(projectDir, path) }.absoluteFile

    private fun checkSize(name: String, value: Int) {
        if (value < CaptureOps.MIN_SIZE || value > CaptureOps.MAX_SIZE) throw OpFailure("'$name' must be from ${CaptureOps.MIN_SIZE} to ${CaptureOps.MAX_SIZE} pixels")
    }

    const val DEFAULT_SECONDS = 30.0
    const val MAX_SECONDS = 600.0
    const val MAX_RECORD_FPS = 30
    const val DEFAULT_SHEET = 12

    /** Loading time on top of the play time before a game that reads the automation file counts as hung. */
    const val STARTUP_GRACE_SECONDS = 30.0

    /** A build that does not read the automation file never quits on its own: it is stopped this long after the play time. */
    const val NO_AUTOMATION_GRACE_SECONDS = 5.0

    const val PLAY_BUILD_DIR = ".skate/play/build"
    const val AUTOMATION_FILE = "automation.json"
    const val LOG_FILE = "game-log.jsonl"
    const val FRAME_TIMES_FILE = "frame-times.txt"
    const val STDOUT_FILE = "stdout.log"
    const val STDERR_FILE = "stderr.log"
    const val SHEET_FILE = "sheet.png"
    const val SEQUENCE_DIR = "sequence"
    const val TRACK_FILE = "tracked.json"

    private const val TRACK_DOC = "Comma-separated entity paths (Parent/Child) whose world position the game reports " +
        "when the play time is up, under 'tracked' ([x, y, z], null when the entity is gone or the game did not " +
        "report it) with 'trackedAt' (seconds since the first frame)"

    private const val INPUT_DOC =
        "Input timeline in real time: a JSONL file (one {\"t\", \"action\", \"value\"|\"press\"|\"tap\"} or " +
            "{\"t\", \"text\"} per line, t in seconds since the first frame) or the events inline as a JSON array; " +
            "actions are project input action ids, text is typed into the focused UI text input"

    val all: List<Operation<*>> = listOf(play)
}
