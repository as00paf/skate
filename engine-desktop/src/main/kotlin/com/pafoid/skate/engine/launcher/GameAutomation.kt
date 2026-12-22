package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputTimeline
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.joml.Vector3f
import java.io.File
import java.io.Writer
import java.util.Collections
import java.util.IdentityHashMap
import java.util.Locale

/**
 * The automation file `project.play` (the CLI and MCP) hands the game through [ENV] (docs/design/CLI-5.md,
 * "project.play"; the editor side writes it in `editor/operations/PlayAutomation.kt`). Without the variable the game
 * runs exactly as exported.
 */
data class GameAutomationConfig(
    val seconds: Double,
    /** A packed scene's file name without extension; null: the project's default scene. */
    val scene: String?,
    val hidden: Boolean,
    val width: Int?,
    val height: Int?,
    val input: InputTimeline?,
    val logFile: File,
    val frameTimesFile: File,
    /** Entity paths (`Parent/Child`) whose world positions the game writes to [trackFile] when the play time ends. */
    val track: List<String> = emptyList(),
    val trackFile: File? = null,
    /** `project.play`'s save folder: the game saves there, not in the player's folder; null: the player's. */
    val savesDir: File? = null,
) {
    /** Window size: the automation's when given, else the project's. */
    fun windowSize(projectWidth: Int, projectHeight: Int): Pair<Int, Int> = (width ?: projectWidth) to (height ?: projectHeight)

    /** A size or a hidden window always plays windowed. */
    val forcesWindow: Boolean get() = width != null || height != null || hidden

    fun fullscreen(project: Boolean): Boolean = project && !forcesWindow

    /**
     * The automation file for this config, the inverse of [parse] (`parse(toJson()) == this` for absolute files):
     * `project.play` writes it for the game to read. [track] is written only with a [trackFile], as [parse] needs.
     */
    fun toJson(): String = pretty.encodeToString(JsonObject.serializer(), buildJsonObject {
        put("version", VERSION)
        put("seconds", seconds)
        put("scene", scene?.let(::JsonPrimitive) ?: JsonNull)
        put("window", if (hidden) "hidden" else "visible")
        put("width", width?.let(::JsonPrimitive) ?: JsonNull)
        put("height", height?.let(::JsonPrimitive) ?: JsonNull)
        putJsonArray("input") {
            input?.toJsonl()?.lineSequence()?.filter { it.isNotBlank() }?.forEach { add(Json.parseToJsonElement(it)) }
        }
        put("logFile", logFile.absolutePath)
        put("frameTimesFile", frameTimesFile.absolutePath)
        if (track.isNotEmpty() && trackFile != null) {
            putJsonArray("track") { track.forEach { add(JsonPrimitive(it)) } }
            put("trackFile", trackFile.absolutePath)
        }
        savesDir?.let { put("savesDir", it.absolutePath) }
    })

    companion object {
        const val ENV = "SKATE_PLAY_AUTOMATION"
        const val VERSION = 1
        private val pretty = Json { prettyPrint = true }

        /** The file [ENV] names, or null when it is not set (a normal game run). */
        fun fromEnvironment(env: Map<String, String> = System.getenv()): GameAutomationConfig? =
            env[ENV]?.takeIf { it.isNotBlank() }?.let { parse(File(it).readText()) }

        /** Throws [IllegalArgumentException] naming the field at fault. */
        fun parse(text: String): GameAutomationConfig {
            val obj = try {
                Json.parseToJsonElement(text.trimStart('\uFEFF')) as? JsonObject
            } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("$ENV: not valid JSON (${e.message?.lineSequence()?.first()})", e)
            } ?: throw IllegalArgumentException("$ENV: the automation file must be a JSON object")

            fun fail(reason: String): Nothing = throw IllegalArgumentException("$ENV: $reason")
            fun primitive(key: String): JsonPrimitive? = when (val v = obj[key]) {
                null, JsonNull -> null
                is JsonPrimitive -> v
                else -> fail("'$key' must be a ${if (key == "input") "JSON array" else "value"}")
            }
            fun string(key: String): String? = primitive(key)?.let { if (it.isString) it.content else fail("'$key' must be a string") }
            fun size(key: String): Int? = primitive(key)?.let { p ->
                p.takeUnless { it.isString }?.intOrNull?.takeIf { it > 0 } ?: fail("'$key' must be a whole number above 0 or null")
            }

            val version = primitive("version")?.takeUnless { it.isString }?.intOrNull
            if (version != VERSION) fail("unsupported version ${obj["version"]} (this game reads version $VERSION)")
            val seconds = primitive("seconds")?.takeUnless { it.isString }?.doubleOrNull?.takeIf { it.isFinite() && it > 0 }
                ?: fail("'seconds' must be a number above 0")
            val hidden = when (val window = string("window") ?: "visible") {
                "visible" -> false
                "hidden" -> true
                else -> fail("'window' must be \"visible\" or \"hidden\", not \"$window\"")
            }
            val track = when (val v = obj["track"]) {
                null, JsonNull -> emptyList()
                is JsonArray -> v.map { e ->
                    (e as? JsonPrimitive)?.takeIf { it.isString }?.content
                        ?: fail("'track' must be an array of entity paths")
                }
                else -> fail("'track' must be an array of entity paths")
            }
            val trackFile = string("trackFile")?.let(::File)
            if (track.isNotEmpty() && trackFile == null) fail("'trackFile' is missing (needed with 'track')")
            val input = when (val v = obj["input"]) {
                null, JsonNull -> null
                is JsonArray -> if (v.isEmpty()) null else InputTimeline.parse(v.toString())
                else -> fail("'input' must be a JSON array (an input timeline)")
            }
            return GameAutomationConfig(
                seconds = seconds,
                scene = string("scene")?.takeIf { it.isNotBlank() },
                hidden = hidden,
                width = size("width"),
                height = size("height"),
                input = input,
                logFile = File(string("logFile") ?: fail("'logFile' is missing")),
                frameTimesFile = File(string("frameTimesFile") ?: fail("'frameTimesFile' is missing")),
                track = track,
                trackFile = trackFile,
                savesDir = string("savesDir")?.takeIf { it.isNotBlank() }?.let(::File),
            )
        }

        /** The packed scene path named [name] (file name without extension, case ignored) among [scenePaths]. */
        fun scenePath(name: String, scenePaths: List<String>): String? =
            scenePaths.firstOrNull { sceneName(it).equals(name, ignoreCase = true) }

        /** `Assets/Scenes/Level1.scene` -> `Level1`. */
        fun sceneName(path: String): String = File(path.replace('\\', '/')).nameWithoutExtension
    }
}

/**
 * Runs [config] in the game: [start] creates the log file (the acknowledgement `project.play` waits for), each
 * [frame] writes its dt, plays the timeline on the first one (and checks its action names on the second), copies
 * new [LoggerService] entries to the log file and requests a clean close [GameAutomationConfig.seconds] after the
 * first frame, writing the tracked entities' world positions to [GameAutomationConfig.trackFile] first; [crash]
 * logs an uncaught exception (source `crash`).
 */
class GameAutomation(
    val config: GameAutomationConfig,
    private val logger: LoggerService,
    private val clock: () -> Double = { System.nanoTime() / 1e9 },
    private val startMillis: Long = System.currentTimeMillis(),
) {
    private var log: Writer? = null
    private var frameTimes: Writer? = null
    private var firstFrameAt: Double? = null
    private var closeRequested = false
    private var namesDefined = false
    private var namesWarned = false
    private val written: MutableSet<LoggerService.LogEntry> = Collections.newSetFromMap(IdentityHashMap())
    private val lock = Any()

    /**
     * The timeline's actions the game does not define, checked each frame from the second until they are all defined:
     * the exported game loads the project's actions when its scene starts playing, which can be frames after the
     * timeline started (splash, scene loading), and scripts can register actions later still. Logged as one warning
     * only when some are still undefined at the end of the run (the close frame or [finish]).
     */
    var unknownActions: List<String> = emptyList()
        private set

    fun start() = synchronized(lock) {
        config.logFile.absoluteFile.parentFile?.mkdirs()
        config.frameTimesFile.absoluteFile.parentFile?.mkdirs()
        log = config.logFile.bufferedWriter()
        frameTimes = config.frameTimesFile.bufferedWriter()
        drainLogs()
    }

    /**
     * One game frame of [dt] seconds, before the engine updates: [playTimeline] starts the input timeline on the first
     * frame and [undefinedActions] names the actions it uses that the game does not define, asked each later frame
     * until it names none ([unknownActions]); [requestClose] is called once, on the first frame at or
     * past the automation's seconds, after the tracked entities' positions ([positionOf]: a path's world position,
     * null when it is not in the scene) are written.
     */
    fun frame(
        dt: Float,
        playTimeline: (InputTimeline) -> Unit,
        undefinedActions: (InputTimeline) -> List<String>,
        positionOf: (String) -> Vector3f? = { null },
        requestClose: () -> Unit,
    ) {
        val now = clock()
        val first = firstFrameAt
        if (first == null) {
            firstFrameAt = now
            config.input?.let(playTimeline)
        } else if (!namesDefined) {
            config.input?.let { timeline -> unknownActions = undefinedActions(timeline) }
            namesDefined = unknownActions.isEmpty()
        }
        if (first != null && !closeRequested && now - first >= config.seconds) {
            closeRequested = true
            warnUnknownActions()
            writeTracked(now - first, positionOf)
            logger.logGame("Automation: ${formatSeconds(config.seconds)} s played; quitting")
            requestClose()
        }
        synchronized(lock) {
            frameTimes?.run { write(formatMs(dt * 1000.0)); write("\n"); flush() }
            drainLogs()
        }
    }

    /** Once per run: the timeline's actions still undefined at its end. */
    private fun warnUnknownActions() {
        if (namesWarned || namesDefined || unknownActions.isEmpty()) return
        namesWarned = true
        val message = "The input timeline names actions this game does not define: ${unknownActions.joinToString()}"
        logger.logGame(message, LoggerService.LogLevel.WARN)
    }

    /** The tracked positions at [seconds] after the first frame; a failure to write them is logged, never fatal. */
    private fun writeTracked(seconds: Double, positionOf: (String) -> Vector3f?) {
        val file = config.trackFile ?: return
        if (config.track.isEmpty()) return
        runCatching {
            val positions = config.track.associateWith { path -> runCatching { positionOf(path) }.getOrNull() }
            file.absoluteFile.parentFile?.mkdirs()
            file.writeText(trackedJson(seconds, positions))
        }.onFailure {
            val message = "Automation: could not write the tracked positions to ${file.path}: $it"
            logger.logGame(message, LoggerService.LogLevel.WARN)
        }
    }

    /** True once [frame] asked the game to close. */
    val closing: Boolean get() = closeRequested

    /** Logs [error] as the crash entry (on stderr too) and flushes everything; the caller exits non-zero. */
    fun crash(error: Throwable) {
        logger.log(error.toString(), LoggerService.LogLevel.ERROR, CRASH_SOURCE, throwable = error)
        synchronized(lock) {
            drainLogs()
            frameTimes?.flush()
        }
    }

    /** Copies the last entries and closes the files. */
    fun finish() = synchronized(lock) {
        warnUnknownActions()
        drainLogs()
        runCatching { log?.close() }
        runCatching { frameTimes?.close() }
        log = null
        frameTimes = null
    }

    /** Entries [logger] holds that are not in the file yet, in order. */
    private fun drainLogs() {
        val out = log ?: return
        val entries = logger.logs.toList()
        // Entries the logger dropped (its cap, clearLogs) can leave the set: keep it to what the logger still holds.
        written.retainAll(Collections.newSetFromMap<LoggerService.LogEntry>(IdentityHashMap()).apply { addAll(entries) })
        var any = false
        for (e in entries) {
            if (!written.add(e)) continue
            writeEntry(secondsOf(e.timestamp), e.level.name, e.source, e.message, e.throwable?.stackTraceToString())
            any = true
        }
        if (any) out.flush()
    }

    private fun writeEntry(seconds: Double, level: String, source: String, message: String, stack: String?) {
        val out = log ?: return
        out.write(entryJson(seconds, level, source, message, stack))
        out.write("\n")
    }

    private fun secondsOf(millis: Long) = ((millis - startMillis).coerceAtLeast(0)) / 1000.0

    companion object {
        const val CRASH_SOURCE = "crash"

        /** One line of the log file: `{"t", "level", "source", "message", "stack"?}`. */
        fun entryJson(seconds: Double, level: String, source: String, message: String, stack: String?): String =
            buildJsonObject {
                put("t", seconds)
                put("level", level)
                put("source", source)
                put("message", message)
                if (stack != null) put("stack", stack)
            }.toString()

        /** The track file: `{"t": seconds since the first frame, "tracked": {"<path>": [x, y, z] | null}}`. */
        fun trackedJson(seconds: Double, positions: Map<String, Vector3f?>): String = buildJsonObject {
            put("t", seconds)
            putJsonObject("tracked") {
                positions.forEach { (path, p) ->
                    val xyz = p?.let { v ->
                        buildJsonArray { listOf(v.x, v.y, v.z).forEach { add(JsonPrimitive(it)) } }
                    }
                    put(path, xyz ?: JsonNull)
                }
            }
        }.toString()

        /** The world position of [path] (`Parent/Child`, live entities only) under [root]; null when it is not. */
        fun worldPosition(root: GameObject, path: String): Vector3f? {
            val node = path.split('/').fold<String, GameObject?>(root) { node, name ->
                node?.children?.firstOrNull { it.name == name && !it.isDead }
            }
            return node?.takeIf { it !== root }?.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f())
        }

        private fun formatMs(ms: Double) = String.format(Locale.ROOT, "%.3f", ms)
        private fun formatSeconds(s: Double) = String.format(Locale.ROOT, "%.1f", s)

        /**
         * Runs [block] (the game); an uncaught exception, on this thread or another, is logged to [automation] as the
         * crash and the process exits with [CRASH_EXIT_CODE]. Without [automation] it runs [block] as it is.
         */
        fun guard(automation: GameAutomation?, exit: (Int) -> Unit = { Runtime.getRuntime().halt(it) }, block: () -> Unit) {
            if (automation == null) return block()
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { _, e -> crashed(automation, e, exit) }
            try {
                block()
                automation.finish()
            } catch (e: Throwable) {
                crashed(automation, e, exit)
            } finally {
                Thread.setDefaultUncaughtExceptionHandler(previous)
            }
        }

        private fun crashed(automation: GameAutomation, e: Throwable, exit: (Int) -> Unit) {
            runCatching { automation.crash(e) }
            runCatching { automation.finish() }
            exit(CRASH_EXIT_CODE)
        }

        const val CRASH_EXIT_CODE = 3
    }
}
