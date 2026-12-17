package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.input.TimelineAt
import com.pafoid.skate.engine.input.TimelineEvent
import com.pafoid.skate.engine.input.TimelineInput
import com.pafoid.skate.engine.render.capture.RunCapture
import com.pafoid.skate.engine.utils.ProjectExporter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File
import java.util.Locale

/**
 * The automation file `project.play` writes and the game player reads (docs/design/CLI-5.md, "project.play"). The
 * player finds it through the environment variable [ENV]; without it the player behaves exactly as an exported game.
 *
 * JSON, version [VERSION]:
 * ```
 * {
 *   "version": 1,
 *   "seconds": 30.0,              // quit cleanly (as the pause menu's Quit) this long after the first frame
 *   "scene": "Level1" | null,     // start scene by name (a packed scene's file name without extension); null: the default scene
 *   "window": "visible" | "hidden",
 *   "width": 1280 | null,         // windowed size; null keeps the project's (then never fullscreen when set)
 *   "height": 720 | null,
 *   "input": [ ... ],             // an InputTimeline JSON array, every event keyed by "t" (seconds since the first frame)
 *   "logFile": "<absolute path>", // created at start; one JSON object per log entry (see PlayLog)
 *   "frameTimesFile": "<absolute path>", // one line per frame: its dt in milliseconds
 *   "track": ["Player", "Level/Ball"],  // optional: entity paths whose world positions the game writes when the time is up
 *   "trackFile": "<absolute path>",     // with track: {"t": seconds since the first frame, "tracked": {"<path>": [x, y, z] | null}}
 *   "savesDir": "<absolute path>"       // optional: the game's save folder instead of the player's
 * }
 * ```
 * Screenshots and video frames do not go through this file: the player's [RunCapture] reads its own environment
 * variables ([captureEnvironment]).
 */
data class PlayAutomation(
    val seconds: Double,
    val scene: String?,
    val hidden: Boolean,
    val width: Int?,
    val height: Int?,
    val input: InputTimeline?,
    val logFile: File,
    val frameTimesFile: File,
    val track: List<String> = emptyList(),
    val trackFile: File? = null,
    /** The game saves here instead of in the player's save folder; null: the player's. */
    val savesDir: File? = null,
) {
    fun toJson(): String = pretty.encodeToString(JsonObject.serializer(), buildJsonObject {
        put("version", VERSION)
        put("seconds", seconds)
        put("scene", scene?.let(::JsonPrimitive) ?: JsonNull)
        put("window", if (hidden) "hidden" else "visible")
        put("width", width?.let(::JsonPrimitive) ?: JsonNull)
        put("height", height?.let(::JsonPrimitive) ?: JsonNull)
        putJsonArray("input") { input?.events?.forEach { add(timelineEvent(it)) } }
        put("logFile", logFile.absolutePath)
        put("frameTimesFile", frameTimesFile.absolutePath)
        if (track.isNotEmpty() && trackFile != null) {
            putJsonArray("track") { track.forEach { add(JsonPrimitive(it)) } }
            put("trackFile", trackFile.absolutePath)
        }
        savesDir?.let { put("savesDir", it.absolutePath) }
    })

    companion object {
        const val VERSION = 1
        const val ENV = "SKATE_PLAY_AUTOMATION"
        private val pretty = Json { prettyPrint = true }

        private fun timelineEvent(e: TimelineEvent) = buildJsonObject {
            when (val at = e.at) {
                is TimelineAt.Seconds -> put("t", at.seconds)
                is TimelineAt.Frame -> put("frame", at.frame)
            }
            put("action", e.action)
            when (val input = e.input) {
                is TimelineInput.Value -> put("value", input.value)
                is TimelineInput.Press -> put("press", input.down)
                TimelineInput.Tap -> put("tap", true)
            }
        }

        /** The player's [RunCapture] variables: shots at [shots] seconds, video frames at [fps] (0: none) into [dir]. */
        fun captureEnvironment(dir: File, shots: List<Double>, fps: Int): Map<String, String> = buildMap {
            put(RunCapture.ENV_DIR, dir.absolutePath)
            if (shots.isNotEmpty()) put(RunCapture.ENV_SHOTS, shots.joinToString(",") { RunCapture.label(it) })
            if (fps > 0) put(RunCapture.ENV_FPS, fps.toString())
        }

        /** Where [RunCapture] writes the shot at [seconds]. */
        fun shotFile(dir: File, seconds: Double): File = File(dir, "shot-${RunCapture.label(seconds)}s.png")

        /** Where [RunCapture] writes video frames (`frame-<ms>.jpg`). */
        fun framesDir(dir: File): File = File(dir, "frames")
    }
}

/** One entry of the player's log file: `{"t": seconds, "level": "INFO|ACTION|WARN|ERROR", "source", "message", "stack"?}`. */
data class PlayLogEntry(val seconds: Double?, val level: String, val source: String, val message: String, val stack: String?) {
    /** An uncaught exception the player logged before it died (source `crash`). */
    val isCrash: Boolean get() = source == CRASH_SOURCE

    companion object {
        const val CRASH_SOURCE = "crash"
    }
}

/** What the game logged and how it ended, read from its files after the run. */
object PlayLogs {
    /** The player's JSONL log; a line that is not a JSON object is kept as an INFO entry, so nothing is lost. */
    fun parse(text: String): List<PlayLogEntry> = text.lineSequence().filter { it.isNotBlank() }.map { line ->
        runCatching {
            val obj = Json.parseToJsonElement(line) as JsonObject
            PlayLogEntry(
                seconds = obj["t"]?.jsonPrimitive?.doubleOrNull,
                level = obj["level"]?.jsonPrimitive?.contentOrNull?.uppercase() ?: "INFO",
                source = obj["source"]?.jsonPrimitive?.contentOrNull ?: "game",
                message = obj["message"]?.jsonPrimitive?.contentOrNull ?: "",
                stack = obj["stack"]?.jsonPrimitive?.contentOrNull,
            )
        }.getOrElse { PlayLogEntry(null, "INFO", "game", line, null) }
    }.toList()

    /**
     * Messages in [stderr] (a player that writes no log file): a line indented with `at `, `Caused by`, `... n more`
     * or a tab continues the message before it. `WARNING:` lines (the JVM's own) are warnings, the rest errors.
     */
    fun stderrMessages(stderr: String): Pair<List<String>, List<String>> {
        val errors = ArrayList<String>()
        val warnings = ArrayList<String>()
        stderr.lineSequence().filter { it.isNotBlank() }.filterNot(::isStackLine).forEach { line ->
            val text = line.trim()
            if (text.startsWith("WARNING:")) warnings += text else errors += text
        }
        return errors to warnings
    }

    private fun isStackLine(line: String): Boolean {
        val t = line.trimStart()
        return line.startsWith("\t") || t.startsWith("at ") || t.startsWith("Caused by:") || t.startsWith("Suppressed:") ||
            Regex("""^\.\.\. \d+ more""").containsMatchIn(t)
    }

    /**
     * The crash report of a game that exited with [exitCode] (non-zero) or logged a crash: the player's crash entry,
     * else the uncaught exception in [stderr] (from `Exception in thread` to the end, at most [MAX_CRASH_LINES]
     * lines), else a JVM fatal error file ([hsErr]), else the exit code alone.
     */
    fun crashReport(exitCode: Int?, entries: List<PlayLogEntry>, stderr: String, hsErr: File?): String {
        entries.lastOrNull { it.isCrash }?.let { e -> return listOfNotNull(e.message, e.stack).joinToString("\n").take(MAX_CRASH_CHARS) }
        val lines = stderr.lines()
        val start = lines.indexOfFirst { it.startsWith("Exception in thread") }
        if (start >= 0) return lines.drop(start).filter { it.isNotBlank() }.take(MAX_CRASH_LINES).joinToString("\n")
        if (hsErr != null) {
            val summary = runCatching { hsErr.readLines().filter { it.startsWith("#") }.take(MAX_HS_ERR_LINES) }.getOrDefault(emptyList())
            return (listOf("The JVM crashed (fatal error, ${hsErr.name})") + summary).joinToString("\n")
        }
        val tail = lines.filter { it.isNotBlank() }.takeLast(MAX_CRASH_LINES)
        return (listOf("The game exited with code $exitCode") + tail).joinToString("\n")
    }

    const val MAX_CRASH_LINES = 60
    const val MAX_CRASH_CHARS = 8_000
    private const val MAX_HS_ERR_LINES = 20

    /** Frame times in ms, one per line; zero, negative and unreadable lines are skipped (the first frame's dt is 0). */
    fun frameTimes(text: String): List<Double> =
        text.lineSequence().mapNotNull { it.trim().toDoubleOrNull() }.filter { it > 0 && it.isFinite() }.toList()

    /** Average frames per second and the 1% low (the fps of the slowest 1% of frames, at least one); null without frames. */
    fun fps(frameMs: List<Double>): Pair<Double, Double>? {
        if (frameMs.isEmpty()) return null
        val avg = frameMs.size * 1000.0 / frameMs.sum()
        val slowest = frameMs.sortedDescending().take(maxOf(1, frameMs.size / 100))
        val low = 1000.0 / slowest.average()
        return round1(avg) to round1(low)
    }

    private fun round1(v: Double) = Math.round(v * 10) / 10.0
}

/** Where the game's screenshots and video come from, and how they become an mp4. */
object PlayCaptures {
    /** `--shot-at` times and `--shot-every` multiples up to [seconds], sorted and distinct. */
    fun shotTimes(at: List<Double>, every: Double?, seconds: Double): List<Double> {
        val periodic = every?.let { step -> generateSequence(step) { it + step }.takeWhile { it <= seconds + 1e-9 }.map { round3(it) }.toList() }.orEmpty()
        return (at + periodic).distinct().sorted()
    }

    /** `2.5,10`: each 0 or more. */
    fun parseTimes(name: String, text: String): List<Double> =
        text.split(',').map { it.trim() }.filter { it.isNotEmpty() }.map {
            it.toDoubleOrNull()?.takeIf { v -> v.isFinite() && v >= 0 } ?: throw OpFailure("'$name' takes times in seconds, 0 or more, not '$it'")
        }.ifEmpty { throw OpFailure("'$name' needs at least one time") }

    /** The video frames [RunCapture] wrote, by their time in ms, sorted. */
    fun videoFrames(framesDir: File): List<Pair<Long, File>> =
        framesDir.listFiles { f -> f.isFile && FRAME.matches(f.name) }.orEmpty()
            .map { FRAME.matchEntire(it.name)!!.groupValues[1].toLong() to it }
            .sortedBy { it.first }

    /**
     * A constant-rate sequence from [frames] (taken whenever the game drew one, so their spacing varies): sequence
     * frame k shows the last frame at or before k / [fps] seconds, until the last frame. Copies go to [dir] as
     * [SEQUENCE_PATTERN]; returns their count.
     */
    fun writeSequence(frames: List<Pair<Long, File>>, fps: Int, dir: File): Int {
        if (frames.isEmpty()) return 0
        dir.mkdirs()
        val end = frames.last().first
        var source = 0
        var k = 0
        while (true) {
            val ms = k * 1000L / fps
            if (ms > end) break
            while (source + 1 < frames.size && frames[source + 1].first <= ms) source++
            frames[source].second.copyTo(File(dir, SEQUENCE_PATTERN.format(Locale.ROOT, k)), overwrite = true)
            k++
        }
        return k
    }

    /** [count] of [items] spread evenly from the first to the last. */
    fun <T> spread(items: List<T>, count: Int): List<T> {
        if (count <= 0 || items.isEmpty()) return emptyList()
        if (count >= items.size) return items
        if (count == 1) return listOf(items[items.size / 2])
        return (0 until count).map { i -> items[Math.round(i * (items.size - 1).toDouble() / (count - 1)).toInt()] }.distinct()
    }

    /** `2.5 s`, `10 s`. */
    fun label(seconds: Double): String = "${RunCapture.label(seconds)} s"

    const val SEQUENCE_PATTERN = "seq-%05d.jpg"
    private val FRAME = Regex("""frame-(\d+)\.jpg""")

    private fun round3(v: Double) = Math.round(v * 1000) / 1000.0
}

/** The tracked positions the game wrote ([PlayAutomation.trackFile]) when its play time was up. */
object PlayTracks {
    /** [seconds] since the first frame (null: the game wrote no file) and each tracked path's `[x, y, z]` or null. */
    data class Tracked(val seconds: Double?, val positions: Map<String, JsonElement>)

    /** Each of [paths] from [file]; a missing or unreadable file, or a path the game did not report, reads as null. */
    fun read(file: File, paths: List<String>): Tracked {
        val obj = file.takeIf { it.isFile }?.let { f ->
            runCatching { Json.parseToJsonElement(f.readText()) as? JsonObject }.getOrNull()
        }
        val reported = obj?.get("tracked") as? JsonObject
        val positions = paths.associateWith { path ->
            val p = reported?.get(path) as? JsonArray
            val xyz = p?.mapNotNull { (it as? JsonPrimitive)?.takeUnless { v -> v.isString }?.doubleOrNull }
            if (xyz != null && xyz.size == 3) JsonArray(xyz.map { JsonPrimitive(it) }) else JsonNull
        }
        return Tracked(obj?.get("t")?.let { (it as? JsonPrimitive)?.doubleOrNull }, positions)
    }
}

/** How `project.play` starts a build: an exported folder or jar, or an exe. */
object GameBuilds {
    /**
     * The command that plays [build]: a `.jar` with [java], an `.exe` as it is, or a folder with (on Windows) its
     * one top-level `.exe` (a jpackage launcher, which brings its own Java), else `skate-game.jar`, else its only
     * top-level `.jar`.
     */
    fun launch(build: File, java: File = currentJava(), windows: Boolean = isWindows()): GameLaunch {
        val target = build.absoluteFile
        if (target.isFile) {
            return when (target.extension.lowercase()) {
                "jar" -> GameLaunch(listOf(java.path, "-jar", target.path), target.parentFile, target)
                "exe" -> GameLaunch(listOf(target.path), target.parentFile, target)
                else -> throw OpFailure("Not a game build: ${target.path} (expected a folder, a .jar or an .exe)")
            }
        }
        if (!target.isDirectory) throw OpFailure("Build not found: ${target.path}")
        val files = target.listFiles { f -> f.isFile }.orEmpty().sortedBy { it.name }
        if (windows) files.filter { it.extension.equals("exe", true) }.singleOrNull()?.let { return GameLaunch(listOf(it.path), target, target) }
        val jar = files.firstOrNull { it.name == GAME_JAR } ?: files.filter { it.extension.equals("jar", true) }.singleOrNull()
            ?: throw OpFailure("No game in ${target.path}: expected $GAME_JAR, one .jar${if (windows) " or one .exe" else ""} (export the game with project.export)")
        return GameLaunch(listOf(java.path, "-jar", jar.path), target, target)
    }

    /** The Java running this tool, which the game jar runs on too. */
    fun currentJava(): File = File(System.getProperty("java.home"), "bin/" + if (isWindows()) "java.exe" else "java")

    /** JVM fatal error files the run left in [dir] (`hs_err_pid<pid>.log`), newest first, modified at or after [since]. */
    fun hsErrFile(dir: File, since: Long): File? =
        dir.listFiles { f -> f.isFile && f.name.startsWith("hs_err_pid") && f.lastModified() >= since }.orEmpty().maxByOrNull { it.lastModified() }

    const val GAME_JAR = ProjectExporter.GAME_JAR

    fun isWindows() = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)
}
