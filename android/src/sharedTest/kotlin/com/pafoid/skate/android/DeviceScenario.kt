package com.pafoid.skate.android

import com.pafoid.skate.engine.core.LoggerService.LogEntry
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.input.InputTimelineException
import com.pafoid.skate.engine.input.TimelineAt
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/** A scenario file a device run cannot play; [message] names the key at fault. */
class DeviceScenarioException(message: String) : IllegalArgumentException(message)

/**
 * A scenario file (docs/scenarios.md) played on the phone by `DeviceScenarioTest`: the pack's game in real
 * time for [seconds], with an input timeline in seconds. A device run is a windowed run, so it keeps the windowed
 * expectations ([fpsLow1], [noErrors], [pass]); the headless ones (`positions`, `images`) and keys (`dt`, `track`)
 * are listed in [skipped] instead of failing the file, so the project's own scenarios run unchanged.
 */
class DeviceScenario(
    val name: String,
    val scene: String?,
    val seconds: Double,
    val input: InputTimeline?,
    val fpsLow1: Double?,
    val noErrors: Boolean,
    val pass: List<String>,
    val skipped: List<String>,
) {
    companion object {
        /** Longer runs would outgrow the device lane's time limit and the frame record. */
        const val MAX_SECONDS = 120.0

        private val TOP_KEYS = setOf("name", "scene", "frames", "seconds", "dt", "input", "track", "expect")
        private val HEADLESS_KEYS = listOf("dt", "track")
        private val EXPECT_KEYS = setOf("positions", "noErrors", "pass", "fpsLow1", "images")
        private val HEADLESS_EXPECT = listOf("positions", "images")

        /**
         * Reads a scenario. [fileName] is the name the report shows (default name: the file name without
         * `.scenario.json`); [readSibling] reads an input timeline file the scenario names, next to it (null: missing).
         */
        fun parse(text: String, fileName: String, readSibling: (String) -> String?): DeviceScenario {
            val root = try {
                Json.parseToJsonElement(text.trimStart('\uFEFF')) as? JsonObject
            } catch (e: SerializationException) {
                throw DeviceScenarioException("$fileName: not valid JSON (${e.message?.lineSequence()?.first()})")
            } ?: throw DeviceScenarioException("$fileName: a scenario is a JSON object")
            (root.keys - TOP_KEYS).firstOrNull()?.let { throw DeviceScenarioException("$fileName: unknown key '$it'") }
            val seconds = root["seconds"]?.let { number(it, "seconds", fileName) }
            if (seconds == null) {
                throw DeviceScenarioException(
                    "$fileName: a device run plays the game in real time: give 'seconds'" +
                        if ("frames" in root) " ('frames' is a headless scenario)" else "",
                )
            }
            if ("frames" in root) throw DeviceScenarioException("$fileName: 'frames' and 'seconds' exclude each other")
            if (seconds <= 0.0 || seconds > MAX_SECONDS) {
                throw DeviceScenarioException("$fileName: 'seconds' must be above 0 and at most ${MAX_SECONDS.toInt()}")
            }
            val expect = root["expect"]?.let {
                it as? JsonObject ?: throw DeviceScenarioException("$fileName: 'expect' is an object")
            } ?: JsonObject(emptyMap())
            (expect.keys - EXPECT_KEYS).firstOrNull()?.let {
                throw DeviceScenarioException("$fileName: unknown expectation '$it'")
            }
            val skipped = HEADLESS_KEYS.filter { it in root } +
                HEADLESS_EXPECT.filter { it in expect }.map { "expect.$it" }
            return DeviceScenario(
                name = root["name"]?.let { string(it, "name", fileName) } ?: fileName.substringAfterLast('/')
                    .removeSuffix(".scenario.json"),
                scene = root["scene"]?.let { string(it, "scene", fileName) },
                seconds = seconds,
                input = root["input"]?.let { input(it, fileName, readSibling) },
                fpsLow1 = expect["fpsLow1"]?.let { number(it, "expect.fpsLow1", fileName) },
                noErrors = expect["noErrors"]?.let {
                    (it as? JsonPrimitive)?.booleanOrNull
                        ?: throw DeviceScenarioException("$fileName: 'expect.noErrors' is true or false")
                } ?: true,
                pass = expect["pass"]?.let { pass(it, fileName) }.orEmpty(),
                skipped = skipped,
            )
        }

        private fun input(element: JsonElement, fileName: String, readSibling: (String) -> String?): InputTimeline {
            val text = when {
                element is JsonArray -> element.toString()
                element is JsonPrimitive && element.isString -> readSibling(element.content)
                    ?: throw DeviceScenarioException("$fileName: no input timeline '${element.content}' next to it")
                else -> throw DeviceScenarioException(
                    "$fileName: 'input' is a timeline file name or an array of events",
                )
            }
            val timeline = try {
                InputTimeline.parse(text)
            } catch (e: InputTimelineException) {
                throw DeviceScenarioException("$fileName: input: ${e.message}")
            }
            if (timeline.events.any { it.at is TimelineAt.Frame }) {
                throw DeviceScenarioException(
                    "$fileName: input: a device run's timeline is in seconds ('t'), not frames",
                )
            }
            return timeline
        }

        private fun pass(element: JsonElement, fileName: String): List<String> =
            (element as? JsonArray)?.map { string(it, "expect.pass", fileName) }
                ?: throw DeviceScenarioException("$fileName: 'expect.pass' is an array of texts")

        private fun number(element: JsonElement, key: String, fileName: String): Double =
            (element as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
                ?: throw DeviceScenarioException("$fileName: '$key' is a number")

        private fun string(element: JsonElement, key: String, fileName: String): String =
            (element as? JsonPrimitive)?.takeIf { it.isString }?.content
                ?: throw DeviceScenarioException("$fileName: '$key' is a text")
    }
}

/** Average fps and the 1% low (the fps of the slowest 1% of frames, at least one), as `project.play` reports them. */
class FrameRates(val avg: Double, val low1: Double, val frames: Int, val seconds: Double) {
    companion object {
        /** From [count] present times in nanoseconds; null under two frames. */
        fun of(times: LongArray, count: Int): FrameRates? {
            if (count < 2) return null
            val ms = DoubleArray(count - 1) { (times[it + 1] - times[it]) / 1e6 }
            ms.sortDescending()
            val total = ms.sum()
            val slowest = ms.take(maxOf(1, ms.size / 100))
            return FrameRates(ms.size * 1000.0 / total, 1000.0 / slowest.average(), ms.size, total / 1000.0)
        }
    }
}

/**
 * What a device scenario run found: its checks and the phone's state beside its frame rate. A run the phone made busy
 * (charging, throttled, battery saver, another app in front: [FpsRun.invalidReasons]) or not on GL ES 3.2 hardware has
 * "fps not valid": its `fpsLow1` check is skipped, not passed or failed. [lines] are the report, each prefixed with
 * [TAG] so the device lane can lift them from logcat.
 */
class DeviceScenarioReport(
    private val scenario: DeviceScenario,
    private val file: String,
    private val run: FpsRun,
    private val rates: FrameRates?,
    private val gles: String,
    private val gles32: Boolean,
    private val logs: List<LogEntry>,
    /** Why the scenario could not play (a missing scene, a crash); null when it played. */
    private val failure: String? = null,
    private val unknownActions: List<String> = emptyList(),
) {
    /** Why the frame rate is not comparable; empty when it is. */
    val fpsInvalidReasons: List<String> =
        run.invalidReasons + if (gles32) emptyList() else listOf("GL ES $gles (not 3.2 hardware)")

    val fpsValid: Boolean get() = fpsInvalidReasons.isEmpty()

    /** One expectation's outcome: [detail] says why it failed or was skipped. */
    class Check(val label: String, val status: Status, val detail: String = "")

    enum class Status { PASS, FAIL, SKIPPED }

    val checks: List<Check> = buildList {
        failure?.let { add(Check("play", Status.FAIL, it)) }
        if (unknownActions.isNotEmpty()) {
            add(Check("input", Status.FAIL, "unknown actions: ${unknownActions.joinToString()}"))
        }
        scenario.fpsLow1?.let { min ->
            val label = "fpsLow1 >= ${fmt(min)}"
            add(
                when {
                    rates == null -> Check(label, Status.FAIL, "no frames recorded")
                    !fpsValid -> Check(label, Status.SKIPPED, "fps not valid")
                    rates.low1 >= min -> Check(label, Status.PASS)
                    else -> Check(label, Status.FAIL, "fps.low1 ${fmt(rates.low1)} < ${fmt(min)}")
                },
            )
        }
        if (scenario.noErrors) {
            val bad = logs.filter { it.level == LogLevel.ERROR || FAIL.containsMatchIn(it.message) }
            add(
                bad.firstOrNull()?.let {
                    val first = it.message.lineSequence().first()
                    Check("noErrors", Status.FAIL, "${bad.size} error line(s), first: $first")
                } ?: Check("noErrors", Status.PASS),
            )
        }
        scenario.pass.forEach { text ->
            val found = logs.any { PASS.containsMatchIn(it.message) && text in it.message }
            val quoted = "\"$text\""
            val label = "pass $quoted"
            val check = if (found) Check(label, Status.PASS) else Check(label, Status.FAIL, "no PASS line has $quoted")
            add(check)
        }
    }

    val passed: Boolean get() = checks.none { it.status == Status.FAIL }

    val lines: List<String>
        get() = buildList {
            add("$TAG ${scenario.name} ($file): ${if (passed) "PASS" else "FAIL"}")
            add("$TAG device: ${device()}")
            val verdict = if (fpsValid) "fps valid" else "fps not valid: ${fpsInvalidReasons.joinToString("; ")}"
            val measured = rates?.let {
                "fps: ${fmt(it.avg)} avg, ${fmt(it.low1)} low1 over ${fmt(it.seconds)} s (${it.frames} frames)"
            } ?: "fps: no frames"
            add("$TAG $measured; $verdict")
            checks.forEach {
                val status = when (it.status) {
                    Status.PASS -> "pass"
                    Status.SKIPPED -> "skipped (${it.detail})"
                    Status.FAIL -> "FAIL: ${it.detail}"
                }
                add("$TAG check ${it.label}: $status")
            }
            scenario.skipped.forEach { add("$TAG skipped $it: headless only") }
        }

    private fun device(): String {
        val front = when (val f = run.foreground) {
            null -> "not read"
            FpsPreconditions.NOTHING_RESUMED -> "nothing"
            else -> f
        }
        return "charging ${yes(run.charging)}, thermal status max ${run.maxThermalStatus}, " +
            "battery saver ${if (run.invalidReasons.contains(POWER_SAVE)) "on" else "off"}, in front $front, " +
            "GL ES $gles, ${run.samples} samples"
    }

    private fun yes(b: Boolean) = if (b) "yes" else "no"

    private fun fmt(v: Double) = "%.1f".format(java.util.Locale.ROOT, v)

    companion object {
        /** The prefix of every report line in logcat. */
        const val TAG = "[device-scenario]"
        private const val POWER_SAVE = "battery saver on"
        private val FAIL = Regex("""\bFAIL\b""")
        private val PASS = Regex("""\bPASS\b""")
    }
}
