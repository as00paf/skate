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

    /** Types [text] as a keyboard does: the focused UI text input takes it. Its event has no action. */
    data class Text(val text: String) : TimelineInput()
}

/**
 * One line of an input timeline: [action] is a project input action id, never a raw key (empty for
 * [TimelineInput.Text]). [player] is the local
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
 * {"t": 3,      "text": "127.0.0.1"}
 * {"frame": 0,  "player": 1, "action": "Steer", "value": 1}
 * ```
 * Each object has `action`, exactly one of `frame` (integer >= 0) and `t` (seconds >= 0), and exactly one of `value`
 * (number), `press` (boolean) and `tap` (`true`). Blank lines are skipped; any other key is an error, so a typo is
 * not silently ignored. An optional `player` (integer 0 until [MAX_LOCAL_PLAYERS]) drives that local player's input
 * instead of the single-player input. A `text` event has neither `action` nor `player`: it types into the focused UI
 * text input.
 */
data class InputTimeline(val events: List<TimelineEvent>) {

    /** Action ids the timeline names that [actions] does not define, in first-use order. */
    fun unknownActions(actions: ActionMap): List<String> =
        events.filter { it.input !is TimelineInput.Text }.map { it.action }.distinct()
            .filter { actions.definition(it) == null }

    /** The timeline as JSONL, one event per line in [events] order; [parse] reads it back to an equal timeline. */
    fun toJsonl(): String = events.joinToString("\n", postfix = if (events.isEmpty()) "" else "\n") { line(it) }

    companion object {
        private fun line(e: TimelineEvent): String {
            val at = when (val a = e.at) {
                is TimelineAt.Frame -> "\"frame\": ${a.frame}"
                is TimelineAt.Seconds -> "\"t\": ${a.seconds}"
            }
            val input = when (val i = e.input) {
                is TimelineInput.Text -> return "{$at, \"text\": ${JsonPrimitive(i.text)}}"
                is TimelineInput.Value -> "\"value\": ${i.value}"
                is TimelineInput.Press -> "\"press\": ${i.down}"
                TimelineInput.Tap -> "\"tap\": true"
            }
            val player = if (e.player >= 0) "\"player\": ${e.player}, " else ""
            return "{$at, $player\"action\": ${JsonPrimitive(e.action)}, $input}"
        }

        private val KEYS = setOf("frame", "t", "player", "action", "value", "press", "tap", "text")
        private val INPUTS = listOf("value", "press", "tap", "text")
        private val STRINGS = setOf("action", "text")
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
            return EventReader(obj, where).read()
        }

        private const val MAX_TEXT = 256
    }

    /** One event's JSON object; an error names [where] it is. */
    private class EventReader(private val obj: JsonObject, private val where: String) {
        fun read(): TimelineEvent {
            (obj.keys - KEYS).firstOrNull()?.let { fail("unknown key '$it' (expected ${KEYS.joinToString()})") }
            val kinds = INPUTS.filter { it in obj }
            if ("text" in kinds) {
                listOf("action", "player").firstOrNull { it in obj }?.let { fail("a 'text' event takes no '$it'") }
            }
            val action = if ("text" in kinds) "" else action()
            val at = at()
            if (kinds.size != 1) fail("give exactly one of 'value', 'press', 'tap' or 'text'")
            return TimelineEvent(at, action, input(kinds.single()), player())
        }

        private fun fail(reason: String): Nothing = throw InputTimelineException("$where: $reason")

        private fun primitive(key: String): JsonPrimitive? = obj[key]?.let {
            it as? JsonPrimitive ?: fail("'$key' must be a ${if (key in STRINGS) "string" else "number or boolean"}")
        }

        private fun action(): String =
            primitive("action")?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
                ?: fail("'action' must be a non-empty string (a project input action id)")

        private fun at(): TimelineAt {
            val frame = primitive("frame")
            val seconds = primitive("t")
            return when {
                frame != null && seconds != null -> fail("give 'frame' or 't', not both")
                frame != null -> TimelineAt.Frame(
                    frame.takeUnless { it.isString }?.intOrNull?.takeIf { it >= 0 }
                        ?: fail("'frame' must be an integer >= 0"),
                )
                seconds != null -> TimelineAt.Seconds(
                    number(seconds)?.takeIf { it >= 0f } ?: fail("'t' must be a number >= 0"),
                )
                else -> fail("missing 'frame' or 't'")
            }
        }

        private fun number(p: JsonPrimitive?): Float? =
            p?.takeUnless { it.isString }?.floatOrNull?.takeIf { it.isFinite() }

        private fun boolean(key: String): Boolean? = primitive(key)?.takeUnless { it.isString }?.booleanOrNull

        private fun input(kind: String): TimelineInput = when (kind) {
            "value" -> TimelineInput.Value(number(primitive("value")) ?: fail("'value' must be a number"))
            "press" -> TimelineInput.Press(boolean("press") ?: fail("'press' must be true or false"))
            "tap" -> if (boolean("tap") == true) TimelineInput.Tap else fail("'tap' must be true")
            else -> TimelineInput.Text(text())
        }

        private fun text(): String {
            val text = primitive("text")?.takeIf { it.isString }?.content
            if (text.isNullOrEmpty() || text.length > MAX_TEXT || text.any(Character::isISOControl)) {
                fail("'text' must be 1 to $MAX_TEXT characters, on one line (submit with the action ui.confirm)")
            }
            return text
        }

        private fun player(): Int {
            val player = primitive("player") ?: return -1
            return player.takeUnless { it.isString }?.intOrNull?.takeIf { it in 0 until MAX_LOCAL_PLAYERS }
                ?: fail("'player' must be an integer from 0 to ${MAX_LOCAL_PLAYERS - 1}")
        }
    }
}
