package com.pafoid.skate.editor.automation

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull

/** One step of a [UiScript]; [line] is its line in the file, for messages. */
sealed class UiStep {
    abstract val line: Int

    /** Frames to wait for the step's item to show before the step fails. */
    abstract val timeout: Int

    enum class Button { LEFT, RIGHT }

    /** A point inside an item's rect, as fractions of its width and height (the centre is 0.5, 0.5). */
    data class Point(val x: Float, val y: Float) {
        companion object {
            val CENTER = Point(0.5f, 0.5f)
        }
    }

    /** A click on the item, or on [at] inside it (a point of the viewport image), with [mods] held. */
    data class Click(
        val path: UiPath,
        val button: Button,
        val double: Boolean,
        override val timeout: Int,
        override val line: Int,
        val at: Point = Point.CENTER,
        val mods: UiKeys.Modifiers = UiKeys.Modifiers.NONE,
    ) : UiStep()

    data class Hover(
        val path: UiPath,
        override val timeout: Int,
        override val line: Int,
        val at: Point = Point.CENTER,
    ) : UiStep()

    /** Brings the dock tab of the window [window] (its key, `window.console`) to the front. */
    data class Tab(val window: String, override val line: Int) : UiStep() {
        override val timeout: Int get() = 0
    }

    data class Type(
        val path: UiPath,
        val text: String,
        val enter: Boolean,
        override val timeout: Int,
        override val line: Int,
    ) : UiStep()

    data class Drag(
        val path: UiPath,
        val dx: Float,
        val dy: Float,
        val frames: Int,
        override val timeout: Int,
        override val line: Int,
    ) : UiStep()

    data class Key(val chord: UiKeys.Chord, override val line: Int) : UiStep() {
        override val timeout: Int get() = 0
    }

    /** Waits [frames] frames, [seconds] seconds or until [path] shows (at most [timeout] frames). */
    data class Wait(
        val frames: Int?,
        val seconds: Float?,
        val path: UiPath?,
        override val timeout: Int,
        override val line: Int,
    ) : UiStep()

    /** The item shows (or, with [visible] false, does not) and its value or text contains [text]. */
    data class Expect(
        val path: UiPath,
        val text: String?,
        val visible: Boolean,
        override val timeout: Int,
        override val line: Int,
    ) : UiStep()

    /** Writes [text] to the Console's Editor tab, as an error when [error], to show how the editor reports it. */
    data class Log(val text: String, val error: Boolean, override val line: Int) : UiStep() {
        val logged: String get() = if (error) "${UiScriptRunner.ERROR_PREFIX} $text" else text
        override val timeout: Int get() = 0
    }

    /** How the step reads in the log: `click popup/30 FPS`. */
    fun describe(): String = when (this) {
        is Click -> "click $path"
        is UiRawStep -> label
        is Hover -> "hover $path"
        is Type -> "type $path"
        is Drag -> "drag $path"
        is Key -> "key ${chord.text}"
        is Wait -> "wait " + (path?.toString() ?: frames?.let { "$it frames" } ?: "${seconds}s")
        is Expect -> "expect $path"
        is Log -> "log"
        is Tab -> "tab $window"
    }
}

/** A script that cannot be read; [message] names the line at fault. */
class UiScriptException(message: String, cause: Throwable? = null) : IllegalArgumentException(message, cause)

/**
 * A UI automation script: JSONL, one step object per line, in the style of input timelines and scenario files
 * (`op` and `path` fields). Blank lines and lines starting with `//` are skipped; an unknown op or key is an error.
 * ```
 * {"op":"click","path":"menu/menu.settings/project_settings"}
 * {"op":"type","path":"window.project_settings/settings.project.metadata/Name","text":"Demo"}
 * {"op":"expect","path":"window.project_settings/lbl.export.target_fps","text":"30 FPS"}
 * ```
 */
data class UiScript(val steps: List<UiStep>) {
    companion object {
        const val DEFAULT_TIMEOUT = 120
        const val DEFAULT_DRAG_FRAMES = 10

        private val COMMON = setOf("op", "timeout")
        private val KEYS = mapOf(
            "click" to setOf("path", "window", "button", "double", "x", "y", "mods"),
            "hover" to setOf("path", "x", "y"),
            "tab" to setOf("window"),
            "type" to setOf("path", "text", "enter"),
            "drag" to setOf("path", "dx", "dy", "frames"),
            "key" to setOf("keys"),
            "wait" to setOf("frames", "seconds", "path"),
            "expect" to setOf("path", "text", "visible"),
            "log" to setOf("text", "error"),
            "shot" to setOf("name"),
        )

        fun parse(text: String): UiScript {
            val steps = text.trimStart('\uFEFF').lines().mapIndexedNotNull { i, raw ->
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("//")) null else step(line, i + 1)
            }
            val names = HashSet<String>()
            steps.filterIsInstance<UiRawStep.Shot>().firstOrNull { !names.add(it.name) }?.let {
                throw UiScriptException("line ${it.line}: another shot is already named '${it.name}'")
            }
            return UiScript(steps)
        }

        private fun step(text: String, line: Int): UiStep {
            val fields = Fields(parseObject(text, line), line)
            val op = fields.string("op") ?: fields.fail("missing 'op' (one of ${KEYS.keys.joinToString()})")
            val allowed = KEYS[op] ?: fields.fail("unknown op '$op' (one of ${KEYS.keys.joinToString()})")
            (fields.keys - COMMON - allowed).firstOrNull()?.let {
                fields.fail("unknown key '$it' for '$op' (expected ${(COMMON + allowed).joinToString()})")
            }
            return RawStepBuilder.build(op, fields) ?: StepBuilder.build(op, fields)
        }

        private fun parseObject(text: String, line: Int): JsonObject {
            val element = try {
                Json.parseToJsonElement(text)
            } catch (e: SerializationException) {
                throw UiScriptException("line $line: not valid JSON (${e.message?.lineSequence()?.first()})", e)
            }
            return element as? JsonObject ?: throw UiScriptException("line $line: a step must be a JSON object")
        }
    }
}

/** The fields of one step's JSON object, read with errors that name the line. */
private class Fields(private val obj: JsonObject, val line: Int) {
    val keys: Set<String> get() = obj.keys
    val timeout: Int by lazy { int("timeout", 1) ?: UiScript.DEFAULT_TIMEOUT }

    fun fail(reason: String): Nothing = throw UiScriptException("line $line: $reason")

    private fun primitive(key: String): JsonPrimitive? =
        obj[key]?.let { it as? JsonPrimitive ?: fail("'$key' must be a value, not an object or array") }

    fun string(key: String): String? =
        primitive(key)?.let { p -> p.takeIf { it.isString }?.content ?: fail("'$key' must be a string") }

    fun int(key: String, min: Int): Int? = primitive(key)?.let { p ->
        p.takeUnless { it.isString }?.intOrNull?.takeIf { it >= min } ?: fail("'$key' must be an integer >= $min")
    }

    fun float(key: String): Float? = primitive(key)?.let { p ->
        p.takeUnless { it.isString }?.floatOrNull?.takeIf { it.isFinite() } ?: fail("'$key' must be a number")
    }

    fun bool(key: String): Boolean? = primitive(key)?.let { p ->
        p.takeUnless { it.isString }?.booleanOrNull ?: fail("'$key' must be true or false")
    }

    fun optionalPath(): UiPath? = string("path")?.let { value ->
        runCatching { UiPath.parse(value) }.getOrElse { fail("'path' has an empty segment: '$value'") }
    }

    fun path(): UiPath = optionalPath() ?: fail("missing 'path'")
}

private object RawStepBuilder {
    private val SHOT_NAME = Regex("[A-Za-z][A-Za-z0-9_-]*")

    fun build(op: String, f: Fields): UiRawStep? = when {
        op == "shot" -> shot(f)
        op == "click" && f.optionalPath() == null -> clickAt(f)
        op == "click" && f.string("window") != null -> f.fail("'click' takes 'path' or 'window', not both")
        op == "type" && f.optionalPath() == null -> type(f)
        else -> null
    }

    private fun clickAt(f: Fields): UiRawStep.ClickAt {
        val x = f.float("x")
        val y = f.float("y")
        if (x == null || y == null) f.fail("missing 'path', or 'x' and 'y' in pixels")
        val button = StepBuilder.button(f)
        val double = f.bool("double") ?: false
        return UiRawStep.ClickAt(f.string("window"), x, y, button, double, f.timeout, f.line, StepBuilder.mods(f))
    }

    private fun type(f: Fields): UiRawStep.TypeFocused {
        val text = f.string("text") ?: f.fail("missing 'text'")
        return UiRawStep.TypeFocused(text, f.bool("enter") ?: true, f.timeout, f.line)
    }

    private fun shot(f: Fields): UiRawStep.Shot {
        val name = f.string("name") ?: f.fail("missing 'name'")
        if (!SHOT_NAME.matches(name)) f.fail("'name' is a letter, then letters, digits, '-' or '_', not '$name'")
        return UiRawStep.Shot(name, f.line)
    }
}

/** Builds each op's [UiStep] from its [Fields]. */
private object StepBuilder {
    fun build(op: String, f: Fields): UiStep = when (op) {
        "click" -> UiStep.Click(f.path(), button(f), f.bool("double") ?: false, f.timeout, f.line, point(f), mods(f))
        "hover" -> UiStep.Hover(f.path(), f.timeout, f.line, point(f))
        "tab" -> tab(f)
        "type" -> {
            val text = f.string("text") ?: f.fail("missing 'text'")
            UiStep.Type(f.path(), text, f.bool("enter") ?: true, f.timeout, f.line)
        }
        "drag" -> drag(f)
        "key" -> UiStep.Key(chord(f), f.line)
        "wait" -> waitStep(f)
        "log" -> log(f)
        else -> UiStep.Expect(f.path(), f.string("text"), f.bool("visible") ?: true, f.timeout, f.line)
    }

    private fun tab(f: Fields) = UiStep.Tab(f.string("window") ?: f.fail("missing 'window'"), f.line)

    private fun point(f: Fields): UiStep.Point {
        val x = f.float("x")
        val y = f.float("y")
        if (x == null && y == null) return UiStep.Point.CENTER
        listOf("x" to x, "y" to y).forEach { (name, v) ->
            if (v != null && v !in 0f..1f) f.fail("'$name' is a fraction of the item, 0 to 1")
        }
        return UiStep.Point(x ?: 0.5f, y ?: 0.5f)
    }

    fun mods(f: Fields): UiKeys.Modifiers {
        val text = f.string("mods") ?: return UiKeys.Modifiers.NONE
        return runCatching { UiKeys.parseModifiers(text) }.getOrElse { f.fail(it.message ?: "bad 'mods'") }
    }

    private fun log(f: Fields): UiStep.Log {
        val text = f.string("text") ?: f.fail("missing 'text'")
        return UiStep.Log(text, f.bool("error") ?: false, f.line)
    }

    fun button(f: Fields): UiStep.Button = when (val b = f.string("button") ?: "left") {
        "left" -> UiStep.Button.LEFT
        "right" -> UiStep.Button.RIGHT
        else -> f.fail("'button' must be 'left' or 'right', not '$b'")
    }

    private fun drag(f: Fields): UiStep.Drag {
        val dx = f.float("dx") ?: 0f
        val dy = f.float("dy") ?: 0f
        if (dx == 0f && dy == 0f) f.fail("'drag' needs 'dx' or 'dy'")
        return UiStep.Drag(f.path(), dx, dy, f.int("frames", 1) ?: UiScript.DEFAULT_DRAG_FRAMES, f.timeout, f.line)
    }

    private fun chord(f: Fields): UiKeys.Chord {
        val keys = f.string("keys") ?: f.fail("missing 'keys'")
        return runCatching { UiKeys.parse(keys) }.getOrElse { f.fail(it.message ?: "bad 'keys'") }
    }

    private fun waitStep(f: Fields): UiStep.Wait {
        val frames = f.int("frames", 0)
        val seconds = f.float("seconds")?.also { if (it < 0f) f.fail("'seconds' must be >= 0") }
        val path = f.optionalPath()
        if (listOfNotNull(frames, seconds, path).size != 1) {
            f.fail("'wait' takes exactly one of 'frames', 'seconds' or 'path'")
        }
        return UiStep.Wait(frames, seconds, path, f.timeout, f.line)
    }
}
