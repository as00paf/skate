package com.pafoid.skate.engine.input

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull

/** When a [TimelineEvent] happens: at a simulated frame (`scene.*` operations) or at a time in seconds (`project.play`). */
sealed class TimelineAt {
    /** Frame 0 is the first frame the timeline plays. */
    data class Frame(val frame: Int) : TimelineAt()

    /** Seconds since the timeline started; fires on the first frame that starts at or after [seconds]. */
    data class Seconds(val seconds: Float) : TimelineAt()
}

/** What a [TimelineEvent] does to its action. */
sealed class TimelineInput {
    /** Holds the action at [value] (an analog value, like a stick: -1..1) until the next event of the action; 0 lets go. */
    data class Value(val value: Float) : TimelineInput()

    /** Holds the action down (value 1) when [down], lets it go otherwise. */
    data class Press(val down: Boolean) : TimelineInput()

    /** Down for exactly one frame, then up: one press of a button. */
    data object Tap : TimelineInput()
}

/**
 * One line of an input timeline: [action] is a project input action id, never a raw key. [player] is the local
 * player whose gamepad it stands for (0-based), or -1 for the single-player input.
 */
data class TimelineEvent(val at: TimelineAt, val action: String, val input: TimelineInput, val player: Int = -1)

/** A timeline that cannot be read; [message] names the line (JSONL) or the event (JSON array) at fault. */
class InputTimelineException(message: String) : IllegalArgumentException(message)

/**
 * Game actions pressed from outside the devices: an agent (the CLI's `--input`) drives a scene copy or the game by
 * action, never by raw key, so one timeline works for keyboard and gamepad games. [events] keep the file's order,
 * which is the order events of the same frame apply in.
 *
 * Text format, one JSON object per line (JSONL) or one JSON array of the same objects:
 * ```
 * {"frame": 0,  "action": "Steer", "value": -0.5}
 * {"frame": 60, "action": "Jump",  "press": true}
 * {"frame": 64, "action": "Jump",  "press": false}
 * {"t": 2.5,    "action": "Pause", "tap": true}
 * {"frame": 0,  "player": 1, "action": "Steer", "value": 1}
 * ```
 * Each object has `action`, exactly one of `frame` (integer >= 0) and `t` (seconds >= 0), and exactly one of `value`
 * (number), `press` (boolean) and `tap` (`true`). Blank lines are skipped; any other key is an error, so a typo is
 * not silently ignored. An optional `player` (integer 0 until [MAX_LOCAL_PLAYERS]) drives that local player's input
 * instead of the single-player input.
 */
data class InputTimeline(val events: List<TimelineEvent>) {

    /** Action ids the timeline names that [actions] does not define, in first-use order. */
    fun unknownActions(actions: ActionMap): List<String> =
        events.map { it.action }.distinct().filter { actions.definition(it) == null }

    /** The timeline as JSONL, one event per line in [events] order; [parse] reads it back to an equal timeline. */
    fun toJsonl(): String = events.joinToString("\n", postfix = if (events.isEmpty()) "" else "\n") { line(it) }

    companion object {
        private fun line(e: TimelineEvent): String {
            val at = when (val a = e.at) {
                is TimelineAt.Frame -> "\"frame\": ${a.frame}"
                is TimelineAt.Seconds -> "\"t\": ${a.seconds}"
            }
            val input = when (val i = e.input) {
                is TimelineInput.Value -> "\"value\": ${i.value}"
                is TimelineInput.Press -> "\"press\": ${i.down}"
                TimelineInput.Tap -> "\"tap\": true"
            }
            val player = if (e.player >= 0) "\"player\": ${e.player}, " else ""
            return "{$at, $player\"action\": ${JsonPrimitive(e.action)}, $input}"
        }

        private val KEYS = setOf("frame", "t", "player", "action", "value", "press", "tap")
        private val json = Json

        /** Reads a JSONL timeline or a JSON array (text whose first non-blank character is `[`). */
        fun parse(text: String): InputTimeline {
            val trimmed = text.trimStart('\uFEFF').trim()
            if (trimmed.startsWith("[")) {
                val array = parseElement(trimmed, "the timeline") as? JsonArray
                    ?: throw InputTimelineException("The timeline is not a JSON array")
                return InputTimeline(array.mapIndexed { i, e -> event(e, "event ${i + 1}") })
            }
            val events = text.trimStart('\uFEFF').lines().mapIndexedNotNull { i, line ->
                if (line.isBlank()) null else event(parseElement(line, "line ${i + 1}"), "line ${i + 1}")
            }
            return InputTimeline(events)
        }

        private fun parseElement(text: String, where: String): JsonElement = try {
            json.parseToJsonElement(text)
        } catch (e: SerializationException) {
            throw InputTimelineException("$where: not valid JSON (${e.message?.lineSequence()?.first()})")
        }

        private fun event(element: JsonElement, where: String): TimelineEvent {
            val obj = element as? JsonObject ?: throw InputTimelineException("$where: an event must be a JSON object")
            fun fail(reason: String): Nothing = throw InputTimelineException("$where: $reason")
            fun primitive(key: String): JsonPrimitive? =
                obj[key]?.let { it as? JsonPrimitive ?: fail("'$key' must be a ${if (key == "action") "string" else "number or boolean"}") }

            (obj.keys - KEYS).firstOrNull()?.let { fail("unknown key '$it' (expected ${KEYS.joinToString()})") }

            val action = primitive("action")?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
                ?: fail("'action' must be a non-empty string (a project input action id)")

            val frame = primitive("frame")
            val seconds = primitive("t")
            val at = when {
                frame != null && seconds != null -> fail("give 'frame' or 't', not both")
                frame != null -> TimelineAt.Frame(
                    frame.takeUnless { it.isString }?.intOrNull?.takeIf { it >= 0 } ?: fail("'frame' must be an integer >= 0")
                )
                seconds != null -> TimelineAt.Seconds(
                    seconds.takeUnless { it.isString }?.floatOrNull?.takeIf { it.isFinite() && it >= 0f } ?: fail("'t' must be a number >= 0")
                )
                else -> fail("missing 'frame' or 't'")
            }

            val given = listOf("value", "press", "tap").filter { it in obj }
            if (given.size != 1) fail("give exactly one of 'value', 'press' or 'tap'")
            val input = when (given.single()) {
                "value" -> TimelineInput.Value(
                    primitive("value")?.takeUnless { it.isString }?.floatOrNull?.takeIf { it.isFinite() } ?: fail("'value' must be a number")
                )
                "press" -> TimelineInput.Press(
                    primitive("press")?.takeUnless { it.isString }?.booleanOrNull ?: fail("'press' must be true or false")
                )
                else -> {
                    if (primitive("tap")?.takeUnless { it.isString }?.booleanOrNull != true) fail("'tap' must be true")
                    TimelineInput.Tap
                }
            }
            val player = primitive("player")?.let { p ->
                p.takeUnless { it.isString }?.intOrNull?.takeIf { it in 0 until MAX_LOCAL_PLAYERS }
                    ?: fail("'player' must be an integer from 0 to ${MAX_LOCAL_PLAYERS - 1}")
            } ?: -1
            return TimelineEvent(at, action, input, player)
        }
    }
}
