package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.capture.ImageCompare
import com.pafoid.skate.engine.assets.AssetRegistry
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import java.io.File
import java.util.Locale

/**
 * One scenario file (docs/scenarios.md, CLI-18): a scene played headless for some frames ([frames], `scene.run`) or the
 * real game in a window for some seconds ([seconds], `project.play`), with an input timeline, and what must hold at the
 * end ([expect]). Every expectation keeps the line it was written on, so a failure names it.
 */
data class Scenario(
    /** As reported: project-relative when the file is in the project. */
    val path: String,
    val name: String,
    val scene: String?,
    val frames: Int?,
    val seconds: Double?,
    val dt: Float,
    /** For [InputTimelines.load]: an absolute file path or the inline events as JSON. */
    val input: String?,
    val inputLine: Int,
    val track: List<String>,
    val expect: List<Expectation>,
    /** The line of the run settings (`scene`, else `frames` or `seconds`, else 1): a run failure points there. */
    val runLine: Int,
    val net: NetRunOptions? = null,
) {
    /** Played by `project.play` in a window, in real time; else by `scene.run` headless. */
    val windowed: Boolean get() = seconds != null

    /** Every entity a position expectation or [track] names, once each. */
    val trackedEntities: List<String>
        get() = (track + expect.filterIsInstance<Expectation.Position>().map { it.entity }).distinct()
}

/** What must hold after a scenario's run. [label] names it in reports (`positions.Ball`, `pass[0]`). */
sealed interface Expectation {
    val line: Int
    val label: String

    /** [entity]'s world position is inside the box; a null bound is open on that axis. */
    data class Position(val entity: String, val min: List<Float?>, val max: List<Float?>, override val line: Int) :
        Expectation {
        override val label get() = "positions.$entity"
    }

    /** No ERROR log and no log line holding the word `FAIL` during the run. */
    data class NoErrors(override val line: Int) : Expectation {
        override val label get() = "noErrors"
    }

    /** A script logged a line holding the word `PASS` and [text] (`TEST BallFalls: PASS`, `PASS ball landed`). */
    data class PassLine(val text: String, val index: Int, override val line: Int) : Expectation {
        override val label get() = "pass[$index]"
    }

    data class PassEveryPeer(val text: String, val peers: List<String>, val index: Int, override val line: Int) :
        Expectation {
        override val label get() = "passEveryPeer[$index]"
    }

    /** The 1% low frame rate of a windowed run is at least [min]. */
    data class FpsLow1(val min: Double, override val line: Int) : Expectation {
        override val label get() = "fpsLow1"
    }

    /**
     * The scene captured for each of [shots] (`scene.capture`, [width] x [height], each shot from its own view)
     * matches its baseline in [baselines] ([ImageShot.baselineName]) under [options] (docs/scenarios.md, CLI-19,
     * CLI-30).
     */
    data class Images(
        val shots: List<ImageShot>,
        val width: Int,
        val height: Int,
        val ui: Boolean,
        val options: ImageCompare.Options,
        val baselines: File,
        override val line: Int,
    ) : Expectation {
        override val label get() = "images"

        fun baseline(shot: ImageShot): File = File(baselines, shot.baselineName)
    }
}

/** A scenario file that cannot be read: [line] is where (1 when the file as a whole is wrong). */
class ScenarioException(val line: Int, message: String) : Exception(message)

private fun invalid(line: Int, message: String): Nothing = throw ScenarioException(line, message)

object ScenarioFiles {
    /** The project folder of scenarios, which the asset registry and packer skip. */
    const val DIR = AssetRegistry.SCENARIOS_DIR
    const val EXTENSION = ".scenario.json"

    internal val AXES = listOf("x", "y", "z")
    private val topKeys = setOf(
        "name", "scene", "frames", "seconds", "dt", "input", "track", "clients", "latencyMs", "loss", "expect",
    )
    private val expectKeys = setOf("positions", "noErrors", "pass", "passEveryPeer", "fpsLow1", "images")
    private const val NO_POSITIONS = "needs a headless scenario ('frames'): the real game reports no positions"
    private const val NO_NET_IMAGES = "needs a scenario without 'clients': scene.capture plays one game"
    private const val NO_IMAGES = "needs a headless scenario ('frames'): only scene.capture's fixed-step shots repeat"

    /** The default baseline folder: next to the scenario, `<file name>.baselines`. */
    const val BASELINES_SUFFIX = ".baselines"

    /** Every `*.scenario.json` under [projectDir]'s `Scenarios` folder, by path. */
    fun discover(projectDir: File): List<File> =
        File(projectDir, DIR).walkTopDown()
            .filter { it.isFile && it.name.endsWith(EXTENSION) }
            .sortedBy { it.invariantSeparatorsPath }
            .toList()

    fun read(file: File, displayPath: String): Scenario {
        if (!file.isFile) invalid(1, "Scenario file not found")
        return parse(file.readText(), displayPath, file.absoluteFile.parentFile)
    }

    /** [text] read as a scenario; an `input` file is resolved against [baseDir] (the scenario's folder). */
    fun parse(text: String, displayPath: String, baseDir: File?): Scenario {
        val root = try {
            Json.parseToJsonElement(text)
        } catch (e: SerializationException) {
            invalid(1, "Not valid JSON: ${e.message?.lineSequence()?.firstOrNull()}")
        }
        val lines = JsonLineLocator(text).locate()
        val fields = Fields(root as? JsonObject ?: invalid(1, "A scenario is a JSON object"), emptyList(), lines)
        fields.onlyKeys(topKeys, "Unknown key")

        val frames = fields.positiveInt("frames")
        val seconds = seconds(fields, frames)
        val windowed = seconds != null
        val dt = dt(fields, windowed)
        val net = net(fields, windowed)
        val track = fields.strings("track", "'track' must be an array of entity paths (Parent/Child)")
        if (track.isNotEmpty() && windowed) invalid(fields.line("track"), "'track' $NO_POSITIONS")

        return Scenario(
            path = displayPath,
            name = fields.string("name") ?: displayPath.substringAfterLast('/').removeSuffix(EXTENSION),
            scene = fields.string("scene"),
            frames = frames,
            seconds = seconds,
            dt = dt,
            input = input(fields.obj["input"], fields.line("input"), baseDir),
            inputLine = fields.line("input"),
            track = track,
            expect = expectations(fields.obj["expect"], windowed, net, lines) { element ->
                if (net != null) invalid(lines[listOf("expect", "images")] ?: 1, "'images' $NO_NET_IMAGES")
                if (windowed) invalid(lines[listOf("expect", "images")] ?: 1, "'images' $NO_IMAGES")
                val defaultBaselines = displayPath.substringAfterLast('/').removeSuffix(EXTENSION) + BASELINES_SUFFIX
                val context = ScenarioImageSpecs.Context(frames ?: QueryOps.DEFAULT_FRAMES, baseDir, defaultBaselines)
                ScenarioImageSpecs.parse(element, lines, context)
            },
            runLine = listOf("scene", "frames", "seconds").firstNotNullOfOrNull { lines[listOf(it)] } ?: 1,
            net = net,
        )
    }

    private fun net(fields: Fields, windowed: Boolean): NetRunOptions? {
        val clients = fields.positiveInt("clients")
        if (clients != null && windowed) {
            invalid(fields.line("clients"), "'clients' needs a headless scenario ('frames')")
        }
        return NetRunOptions.of(clients, fields.number("latencyMs"), fields.number("loss")) { key, message ->
            invalid(fields.line(key), message)
        }
    }

    /** `seconds`, a windowed scenario's play time; never with `frames`. */
    private fun seconds(fields: Fields, frames: Int?): Double? {
        val seconds = fields.number("seconds") ?: return null
        if (seconds <= 0 || seconds > PlayOps.MAX_SECONDS) {
            invalid(fields.line("seconds"), "'seconds' must be more than 0 and at most ${PlayOps.MAX_SECONDS.toInt()}")
        }
        if (frames != null) {
            invalid(fields.line("seconds"), "Give 'frames' (headless, scene.run) or 'seconds' (windowed, project.play)")
        }
        return seconds
    }

    private fun dt(fields: Fields, windowed: Boolean): Float {
        val dt = fields.number("dt") ?: return QueryOps.DEFAULT_DT
        if (windowed) invalid(fields.line("dt"), "'dt' is headless only: a windowed scenario plays in real time")
        if (dt <= 0) invalid(fields.line("dt"), "'dt' must be a positive number")
        return dt.toFloat()
    }

    private fun input(element: JsonElement?, line: Int, baseDir: File?): String? = when {
        element == null -> null
        element is JsonArray -> element.toString()
        element is JsonPrimitive && element.isString -> {
            val named = File(element.content)
            val file = if (named.isAbsolute || baseDir == null) named else File(baseDir, named.path)
            if (!file.isFile) invalid(line, "Input timeline not found: ${element.content}")
            file.absolutePath
        }
        else -> invalid(line, "'input' must be a timeline file (relative to the scenario) or an array of events")
    }

    private fun expectations(
        element: JsonElement?,
        windowed: Boolean,
        net: NetRunOptions?,
        lines: Map<List<String>, Int>,
        images: (JsonElement) -> Expectation.Images,
    ): List<Expectation> {
        if (element == null || element is JsonNull) return listOf(Expectation.NoErrors(1))
        val obj = element as? JsonObject ?: invalid(lines[listOf("expect")] ?: 1, "'expect' must be an object")
        val expect = Fields(obj, listOf("expect"), lines)
        expect.onlyKeys(expectKeys, "Unknown expectation")
        val out = ArrayList<Expectation>()

        obj["positions"]?.let {
            if (windowed) invalid(expect.line("positions"), "'positions' $NO_POSITIONS")
            out += ScenarioBoxes.positions(it) { entity -> expect.line("positions", entity) }
        }
        if (expect.bool("noErrors") != false) {
            out += Expectation.NoErrors(expect.line(if ("noErrors" in obj) "noErrors" else null))
        }
        val pass = expect.strings("pass", "'pass' must be an array of texts a script logs with PASS")
        pass.forEachIndexed { i, text -> out += Expectation.PassLine(text, i, expect.line("pass", "$i")) }
        out += passEveryPeer(expect, net)
        expect.number("fpsLow1")?.let { out += fpsLow1(it, expect.line("fpsLow1"), windowed) }
        obj["images"]?.let { out += images(it) }
        return out
    }

    private fun passEveryPeer(expect: Fields, net: NetRunOptions?): List<Expectation> {
        val texts = expect.strings("passEveryPeer", "'passEveryPeer' must be an array of texts a script logs with PASS")
        if (texts.isEmpty()) return emptyList()
        val peers = net?.peers
            ?: invalid(expect.line("passEveryPeer"), "'passEveryPeer' checks need 'clients' (offline, use 'pass')")
        return texts.mapIndexed { i, text ->
            Expectation.PassEveryPeer(text, peers, i, expect.line("passEveryPeer", "$i"))
        }
    }

    private fun fpsLow1(min: Double, line: Int, windowed: Boolean): Expectation.FpsLow1 {
        if (min <= 0) invalid(line, "'fpsLow1' must be a positive number of frames per second")
        if (!windowed) invalid(line, "'fpsLow1' needs a windowed scenario ('seconds'): headless has no frame rate")
        return Expectation.FpsLow1(min, line)
    }

    /** Typed reads of [obj]'s members, failing at their line; [path] is [obj]'s own path in the file. */
    internal class Fields(val obj: JsonObject, val path: List<String>, val lines: Map<List<String>, Int>) {
        fun line(vararg key: String?): Int = lines[path + key.filterNotNull()] ?: lines[path] ?: 1

        fun onlyKeys(allowed: Set<String>, what: String) {
            val unknown = obj.keys.firstOrNull { it !in allowed } ?: return
            invalid(line(unknown), "$what '$unknown' (allowed: ${allowed.joinToString()})")
        }

        private fun primitive(key: String): JsonPrimitive? =
            obj[key]?.let { it as? JsonPrimitive ?: invalid(line(key), "'$key' must be a value") }

        fun string(key: String): String? =
            primitive(key)?.let { p -> p.content.takeIf { p.isString } ?: invalid(line(key), "'$key' must be text") }

        fun number(key: String): Double? = primitive(key)?.let { p ->
            p.takeIf { !it.isString }?.doubleOrNull?.takeIf { it.isFinite() }
                ?: invalid(line(key), "'$key' must be a number")
        }

        fun bool(key: String): Boolean? =
            primitive(key)?.let { it.booleanOrNull ?: invalid(line(key), "'$key' must be true or false") }

        fun positiveInt(key: String): Int? = primitive(key)?.let { p ->
            p.takeIf { !it.isString }?.intOrNull?.takeIf { it > 0 }
                ?: invalid(line(key), "'$key' must be a positive integer")
        }

        /** An array of non-blank strings; empty when [key] is missing. */
        fun strings(key: String, message: String): List<String> {
            val items = obj[key]?.let { it as? JsonArray ?: invalid(line(key), message) } ?: return emptyList()
            return items.mapIndexed { i, e ->
                (e as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
                    ?: invalid(line(key, "$i"), message)
            }
        }
    }
}

/** Position boxes of `expect.positions`: `{"min", "max"}` with open `null` bounds, or `{"at", "within"}`. */
internal object ScenarioBoxes {
    private const val BOX = "a box is {\"min\", \"max\"} or {\"at\", \"within\"}"

    /** `expect.positions`: each entity's box, at [line] (the entity's line in the file). */
    fun positions(element: JsonElement, line: (String?) -> Int): List<Expectation.Position> {
        val boxes = element as? JsonObject ?: invalid(line(null), "'positions' maps entities to boxes")
        return boxes.map { (entity, box) -> positionBox(entity, box, line(entity)) }
    }

    /** `{"min": [x, y, z], "max": [x, y, z]}` (null is open) or `{"at": [x, y, z], "within": r | [rx, ry, rz]}`. */
    private fun positionBox(entity: String, box: JsonElement, line: Int): Expectation.Position {
        val obj = box as? JsonObject ?: invalid(line, "positions.$entity: $BOX")
        val what = "positions.$entity:"
        return when {
            obj.keys == setOf("at", "within") -> {
                val at = vector(obj["at"], allowNull = false, line, "$what 'at'")!!.map { it!! }
                val within = within(obj.getValue("within"), line, what)
                Expectation.Position(entity, at.zip(within) { a, r -> a - r }, at.zip(within) { a, r -> a + r }, line)
            }
            obj.keys.isNotEmpty() && obj.keys.all { it == "min" || it == "max" } -> {
                val min = vector(obj["min"], allowNull = true, line, "$what 'min'") ?: listOf(null, null, null)
                val max = vector(obj["max"], allowNull = true, line, "$what 'max'") ?: listOf(null, null, null)
                val inverted = (0..2).firstOrNull { i -> low(min[i]) > high(max[i]) }
                if (inverted != null) invalid(line, "$what min is above max on ${ScenarioFiles.AXES[inverted]}")
                Expectation.Position(entity, min, max, line)
            }
            else -> invalid(line, "$what $BOX")
        }
    }

    fun low(bound: Float?) = bound ?: Float.NEGATIVE_INFINITY

    fun high(bound: Float?) = bound ?: Float.POSITIVE_INFINITY

    /** `[x, y, z]`; null when [element] is missing. */
    private fun vector(element: JsonElement?, allowNull: Boolean, line: Int, what: String): List<Float?>? {
        if (element == null) return null
        val items = (element as? JsonArray)?.takeIf { it.size == 3 } ?: invalid(line, "$what must be [x, y, z]")
        return items.map { e ->
            val value = (e as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.toFloat()
            if (value == null && !(allowNull && e is JsonNull)) {
                invalid(line, "$what must hold numbers${if (allowNull) " or null" else ""}")
            }
            value
        }
    }

    private fun within(element: JsonElement, line: Int, what: String): List<Float> {
        val radius = (element as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.toFloat()
        val radii = radius?.let { listOf(it, it, it) }
            ?: vector(element as? JsonArray, allowNull = false, line, "$what 'within'")?.map { it!! }
            ?: invalid(line, "$what 'within' must be a distance or [x, y, z]")
        if (radii.any { it < 0f }) invalid(line, "$what 'within' must not be negative")
        return radii
    }
}

/** `expect.images` (CLI-19): which frames to shoot, how, and how close to the baselines they must be. */
internal object ScenarioImageSpecs {
    /** The scenario's [frames] (shots are 0 to [frames]) and where a relative `baselines` folder is resolved. */
    class Context(val frames: Int, val baseDir: File?, val defaultBaselines: String)

    const val DEFAULT_WIDTH = 640
    const val DEFAULT_HEIGHT = 360
    private val keys = setOf(
        "at", "width", "height", "ui", "tolerance", "perceptual", "maxDiff", "masks", "baselines",
    ) + ScenarioImageShots.viewKeys
    private val path = listOf("expect", "images")
    private const val MASK = "'masks' must be an array of [x, y, width, height] in pixels"

    fun parse(element: JsonElement, lines: Map<List<String>, Int>, context: Context): Expectation.Images {
        val line = lines[path] ?: 1
        val obj = element as? JsonObject ?: invalid(line, "'images' must be an object ({} for the defaults)")
        val f = ScenarioFiles.Fields(obj, path, lines)
        f.onlyKeys(keys, "Unknown image option")
        val width = size(f, "width", DEFAULT_WIDTH)
        val height = size(f, "height", DEFAULT_HEIGHT)
        val options = ImageCompare.Options(
            tolerance = tolerance(f),
            perceptual = share(f, "perceptual"),
            maxDiff = share(f, "maxDiff"),
            masks = masks(f, width, height),
        )
        return Expectation.Images(
            shots = ScenarioImageShots.parse(f, context.frames),
            width = width,
            height = height,
            ui = f.bool("ui") ?: true,
            options = options,
            baselines = baselines(f, context),
            line = line,
        )
    }

    private fun tolerance(f: ScenarioFiles.Fields): Int {
        val t = f.number("tolerance") ?: return ImageCompare.DEFAULT_TOLERANCE
        val whole = t == Math.floor(t) && t in 0.0..ImageCompare.MAX_LEVEL.toDouble()
        if (!whole) invalid(f.line("tolerance"), "'tolerance' must be a whole number of levels from 0 to 255")
        return t.toInt()
    }

    /** `baselines` relative to the scenario's folder, else `<file name>.baselines` next to it. */
    private fun baselines(f: ScenarioFiles.Fields, context: Context): File {
        val named = f.string("baselines") ?: context.defaultBaselines
        val file = File(named)
        return (if (file.isAbsolute || context.baseDir == null) file else File(context.baseDir, named)).absoluteFile
    }

    private fun size(f: ScenarioFiles.Fields, key: String, default: Int): Int {
        val value = f.positiveInt(key) ?: return default
        if (value < CaptureOps.MIN_SIZE || value > CaptureOps.MAX_SIZE) {
            invalid(f.line(key), "'$key' must be from ${CaptureOps.MIN_SIZE} to ${CaptureOps.MAX_SIZE} pixels")
        }
        return value
    }

    private fun share(f: ScenarioFiles.Fields, key: String): Double {
        val value = f.number(key) ?: return 0.0
        if (value !in 0.0..1.0) invalid(f.line(key), "'$key' must be from 0 to 1")
        return value
    }

    private fun masks(f: ScenarioFiles.Fields, width: Int, height: Int): List<ImageCompare.Mask> {
        val items = f.obj["masks"] ?: return emptyList()
        val array = items as? JsonArray ?: invalid(f.line("masks"), MASK)
        return array.mapIndexed { i, e ->
            val line = f.line("masks", "$i")
            val v = (e as? JsonArray)?.takeIf { it.size == 4 }?.map { n ->
                (n as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull ?: invalid(line, MASK)
            } ?: invalid(line, MASK)
            val positive = v[2] > 0 && v[3] > 0
            if (!positive || v[0] !in 0..width - v[2] || v[1] !in 0..height - v[3]) {
                invalid(line, "masks[$i] must lie inside the $width x $height image with a positive size")
            }
            ImageCompare.Mask(v[0], v[1], v[2], v[3])
        }
    }
}

/** What a scenario's run left behind, for [ScenarioChecks]. */
data class ScenarioOutcome(
    /** Tracked entities' world positions; null when the entity is gone. */
    val positions: Map<String, List<Float>?> = emptyMap(),
    val logs: List<ScenarioLog> = emptyList(),
    val fpsLow1: Double? = null,
    /** The run itself failed (a script error, a crash, a missing scene): no expectation can be checked. */
    val runError: String? = null,
    /** Input actions the timeline names that the project does not have. */
    val unknownActions: List<String> = emptyList(),
    /** One check per `expect.images` shot, compared already ([ScenarioImages]). */
    val images: List<ScenarioCheck> = emptyList(),
    /** The baseline, shot and diff sheet of the failed shots. */
    val imageSheet: File? = null,
)

data class ScenarioLog(val level: String, val message: String)

data class ScenarioCheck(val line: Int, val label: String, val status: Status, val detail: String) {
    enum class Status { PASS, FAIL, SKIP }
}

/** A scenario's expectations held against its [ScenarioOutcome]. */
object ScenarioChecks {
    /** A test script's verdict: the upper-case word anywhere in the message (`TEST BallFalls: PASS`, `PASS landed`). */
    private val passWord = Regex("""\bPASS\b""")
    private val failWord = Regex("""\bFAIL\b""")
    private const val MAX_LISTED = 5

    fun evaluate(scenario: Scenario, outcome: ScenarioOutcome): List<ScenarioCheck> {
        if (outcome.runError != null) {
            val skipped = scenario.expect.map {
                ScenarioCheck(it.line, it.label, ScenarioCheck.Status.SKIP, "not checked: the run failed")
            }
            return listOf(ScenarioCheck(scenario.runLine, "run", ScenarioCheck.Status.FAIL, outcome.runError)) + skipped
        }
        val input = outcome.unknownActions.takeIf { it.isNotEmpty() }?.let {
            val detail = "unknown input actions: ${it.joinToString()}"
            ScenarioCheck(scenario.inputLine, "input", ScenarioCheck.Status.FAIL, detail)
        }
        return listOfNotNull(input) + scenario.expect.flatMap { e ->
            if (e is Expectation.Images) images(e, outcome) else listOf(check(e, outcome))
        }
    }

    /** One check per shot; a shot the run did not compare fails. */
    private fun images(e: Expectation.Images, outcome: ScenarioOutcome): List<ScenarioCheck> = e.shots.map { shot ->
        outcome.images.firstOrNull { it.label == shot.label }
            ?: ScenarioCheck(
                e.line, shot.label, ScenarioCheck.Status.FAIL, "no shot of frame ${shot.frame} was compared",
            )
    }

    private fun check(e: Expectation, outcome: ScenarioOutcome): ScenarioCheck = when (e) {
        is Expectation.Position -> position(e, outcome)
        is Expectation.NoErrors -> noErrors(e, outcome.logs)
        is Expectation.PassEveryPeer -> passEveryPeer(e, outcome.logs)
        is Expectation.PassLine -> {
            val line = passLines(outcome.logs, e.text).firstOrNull()
            if (line != null) pass(e, line) else fail(e, "no log line holds PASS and '${e.text}'")
        }
        is Expectation.FpsLow1 -> when {
            outcome.fpsLow1 == null -> fail(e, "the run measured no frame rate")
            outcome.fpsLow1 >= e.min -> pass(e, "fps.low1 ${outcome.fpsLow1} >= ${e.min}")
            else -> fail(e, "fps.low1 ${outcome.fpsLow1} < ${e.min}")
        }
        is Expectation.Images -> error("images are checked per shot")
    }

    private fun passLines(logs: List<ScenarioLog>, text: String): List<String> =
        logs.map { it.message }.filter { passWord.containsMatchIn(it) && text in it }

    private fun passEveryPeer(e: Expectation.PassEveryPeer, logs: List<ScenarioLog>): ScenarioCheck {
        val lines = passLines(logs, e.text)
        val missing = e.peers.filter { peer -> lines.none { it.startsWith(NetSceneRun.prefix(peer)) } }
        if (missing.isEmpty()) return pass(e, "logged by ${e.peers.joinToString()}")
        return fail(e, "no log line holds PASS and '${e.text}' on ${missing.joinToString()}")
    }

    private fun noErrors(e: Expectation, logs: List<ScenarioLog>): ScenarioCheck {
        val errors = logs.filter { it.level == "ERROR" || failWord.containsMatchIn(it.message) }.map { it.message }
        if (errors.isEmpty()) return pass(e, "no ERROR log, no FAIL line")
        val listed = errors.take(MAX_LISTED).joinToString("; ") + if (errors.size > MAX_LISTED) "; ..." else ""
        return fail(e, "${errors.size} error(s): $listed")
    }

    private fun position(e: Expectation.Position, outcome: ScenarioOutcome): ScenarioCheck {
        val at = outcome.positions[e.entity] ?: return fail(e, "${e.entity} is gone at the end of the run")
        val outside = (0..2).filter { i -> at[i] < ScenarioBoxes.low(e.min[i]) || at[i] > ScenarioBoxes.high(e.max[i]) }
        val where = "${e.entity} at ${vec(at)}"
        val axes = outside.joinToString(", ") { ScenarioFiles.AXES[it] }
        return when {
            outside.isEmpty() -> pass(e, "$where is inside the box")
            else -> fail(e, "$where is outside min ${vec(e.min)} max ${vec(e.max)} on $axes")
        }
    }

    private fun vec(v: List<Float?>) =
        v.joinToString(", ", "[", "]") { it?.let { f -> "%.3f".format(Locale.ROOT, f) } ?: "null" }

    private fun pass(e: Expectation, detail: String) = ScenarioCheck(e.line, e.label, ScenarioCheck.Status.PASS, detail)

    private fun fail(e: Expectation, detail: String) = ScenarioCheck(e.line, e.label, ScenarioCheck.Status.FAIL, detail)
}

/**
 * The line each value of a JSON text starts on, by its path of object keys and array indexes (an object member's
 * line is its key's). The text must be valid JSON (parse it first).
 */
internal class JsonLineLocator(private val text: String) {
    private var i = 0
    private var line = 1
    private val lines = HashMap<List<String>, Int>()

    fun locate(): Map<List<String>, Int> {
        value(emptyList())
        return lines
    }

    private fun skipSpace() {
        while (i < text.length && text[i].isWhitespace()) {
            if (text[i] == '\n') line++
            i++
        }
    }

    private fun value(path: List<String>) {
        skipSpace()
        lines.putIfAbsent(path, line)
        when (text.getOrNull(i)) {
            '{' -> members('}') { member(path) }
            '[' -> members(']') { index -> value(path + "$index") }
            '"' -> string()
            null -> Unit
            else -> while (i < text.length && text[i] !in ",]}" && !text[i].isWhitespace()) i++
        }
    }

    private fun member(path: List<String>) {
        val keyLine = line
        val key = string()
        skipSpace()
        i++ // ':'
        lines[path + key] = keyLine
        value(path + key)
    }

    private inline fun members(close: Char, member: (Int) -> Unit) {
        i++
        skipSpace()
        if (text.getOrNull(i) == close) {
            i++
            return
        }
        var index = 0
        var more = true
        while (more && i < text.length) {
            skipSpace()
            member(index++)
            skipSpace()
            more = text.getOrNull(i) == ','
            i++
        }
    }

    private fun string(): String {
        val out = StringBuilder()
        i++ // opening quote
        while (i < text.length && text[i] != '"') {
            if (text[i] == '\\' && i + 1 < text.length) escape(out) else out.append(text[i++])
        }
        i++ // closing quote
        return out.toString()
    }

    /** The escape at [i] (a backslash) appended to [out]. */
    private fun escape(out: StringBuilder) {
        val c = text[i + 1]
        if (c == 'u') {
            val code = text.substring(i + 2, minOf(i + UNICODE_ESCAPE, text.length)).toIntOrNull(HEX)
            code?.let { out.append(it.toChar()) }
            i += UNICODE_ESCAPE
            return
        }
        out.append(SIMPLE_ESCAPES[c] ?: c)
        i += 2
    }

    private companion object {
        const val HEX = 16
        const val UNICODE_ESCAPE = 6
        val SIMPLE_ESCAPES = mapOf('n' to '\n', 't' to '\t', 'r' to '\r', 'b' to '\b', 'f' to '\u000C')
    }
}
