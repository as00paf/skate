package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.editor.operations.OpParam
import com.pafoid.skate.editor.operations.OpParamType
import com.pafoid.skate.editor.operations.OperationSearch
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.render.rhi.GraphicsBackend
import com.pafoid.skate.engine.utils.ExportTarget
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.TemplateRegistry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

sealed interface CliCommand {
    data object Help : CliCommand

    data class CommandHelp(val text: String) : CliCommand

    data object Version : CliCommand
    data class Create(
        val name: String,
        val directory: String,
        val settings: NewProjectSettings = NewProjectSettings(EmptyTemplate.ID, includeAiFiles = true),
    ) : CliCommand
    data class Validate(val project: String) : CliCommand
    data class Pack(val project: String, val stats: Boolean = false) : CliCommand
    data class Export(
        val project: String,
        val output: String,
        val target: ExportTarget? = null,
        val androidSdk: String? = null,
        val bundle: Boolean = false,
    ) : CliCommand
    data class Sample(val dir: String, val name: String = CliArguments.DEFAULT_SAMPLE) : CliCommand
    data class Run(
        val project: String,
        val scene: String?,
        val frames: Int,
        val dt: Float,
        val input: String? = null,
        val track: String? = null,
        val clients: Int? = null,
        val latencyMs: Int? = null,
        val loss: Float? = null,
    ) : CliCommand

    data class Test(
        val project: String,
        val scenarios: List<String> = emptyList(),
        val windowed: Boolean = false,
        val updateBaselines: Boolean = false,
    ) : CliCommand

    data class Ops(val area: String? = null, val grep: String? = null) : CliCommand
    data class AiUpdate(val project: String, val force: Boolean = false) : CliCommand
    data class OnlineSyncBoards(val project: String) : CliCommand
    data class OnlineClearBoard(val project: String, val board: String, val confirm: Boolean = false) : CliCommand
    data class CacheStats(val project: String) : CliCommand
    data class CacheClear(val project: String) : CliCommand
    data class Op(val id: String, val project: String, val args: JsonObject, val dryRun: Boolean = false) : CliCommand
    data class Batch(val project: String, val file: String, val dryRun: Boolean = false) : CliCommand
}

class CliParseException(message: String) : Exception(message)

object CliArguments {
    const val DEFAULT_SAMPLE = "feature-showcase"
    val SAMPLES: List<String> = TemplateRegistry.sampleNames.keys.toList()
    const val DEFAULT_FRAMES = 60
    const val DEFAULT_DT = 1f / 60f
    const val DRY_RUN = "--dry-run"
    const val BUNDLE = "--bundle"
    const val CONFIRM = "--confirm"
    const val WINDOWED = "--windowed"
    const val UPDATE_BASELINES = "--update-baselines"

    val usage: String = """
        Usage: skate <command> [options]

        Commands:
          create <name> [--dir <folder>] [--template <id>] [--physics bullet|simple|jolt]
                 [--graphics opengl|vulkan] [--fps <n>|uncapped] [--engine-defaults copy|reference]
                 [--splash <png/jpg>] [--no-ai-files] [--vcs]
                                                    Create a new project (default folder: current directory,
                                                    default template: empty), with its AI files (AGENTS.md,
                                                    skills, agents, MCP config) unless --no-ai-files.
                                                    Templates: ${TemplateRegistry.ids().joinToString()}
          validate <project>                        Validate a project file and the assets it references
          pack <project> [--stats]                  Pack project assets into Builds/game.bin; --stats prints the
                                                    pack index's size, entries and decode time (AST-32)
          export <project> --out <folder> [--target ${ExportTarget.entries.joinToString("|") { it.name.lowercase() }}]
                 [--android-sdk <folder>] [--bundle]
                                                    Export the game into <folder> as the editor does (project.export);
                                                    default target pack_only (game.bin only, no game jar); android
                                                    writes a signed <name>.apk (needs the Android SDK and the player
                                                    template, see docs/android.md); android --bundle writes the App
                                                    Bundle <name>.aab for Google Play instead, signed with the
                                                    project's upload key (password in SKATE_APK_STORE_PASSWORD)
          run <project> [--scene <name>] [--frames <n>] [--dt <seconds>] [--input <timeline.jsonl>]
                 [--track <path,...>] [--clients <n> [--latency <ms>] [--loss <0..1>]]
                                                    Play a copy of a scene headless as the game does (physics,
                                                    systems, scripts) and print engine stats (scene.run); fails when
                                                    the game's Code/ or a script does not compile or throws;
                                                    --input presses project input actions, or raw keys and
                                                    buttons, by frame (docs/scenarios.md); --track
                                                    prints entities' end positions; --clients runs a host and n
                                                    clients over an in-process network and prints PASS/FAIL lines
          test <project> [<scenario>...] [--windowed] [--update-baselines]
                                                    Run scenario files and check their expectations (scenario.run,
                                                    docs/scenarios.md); default every Scenarios/*.scenario.json;
                                                    prints a JSON report and each failure as file:line: message,
                                                    exits 1 on any failure; windowed scenarios are skipped unless
                                                    --windowed; --update-baselines rewrites the image baselines
                                                    (expect.images) from this run's shots
          sample [${SAMPLES.joinToString("|")}] [--dir <folder>]
                                                    Generate a sample project (see docs/samples.md)
          ops [--area <area>] [--grep <words>...]   List the editor operations and their options; --grep lists
                                                    only those whose id, description or options contain every word
          op <id> <project> [--<option> <value>]... [--dry-run]
                                                    Run one operation; edits are saved unless --dry-run
          batch <project> <file.jsonl> [--dry-run]  Run one operation per line ({"op": <id>, "args": {...}}) in one
                                                    session, stopping at the first failure; saved at the end
          ai update <project> [--force]             Update the project's AI files (AGENTS.md, skills, agents) to
                                                    this engine's kit; files you changed are kept, with the new
                                                    version beside them as <file>.new, unless --force
          online sync-boards <project>              Send the project's leaderboards (Online settings) to the Skate
                                                    online service (online.syncBoards); needs the service admin's
                                                    SKATE_ONLINE_ADMIN_TOKEN in the environment
          online clear-board <project> <board> --confirm
                                                    Delete every score of one leaderboard on the online service
                                                    (online.clearBoard); it cannot be undone, and without --confirm
                                                    nothing is sent; for the human, never an agent; needs
                                                    SKATE_ONLINE_ADMIN_TOKEN in the environment
          cache stats <project>                     Print the project's import cache (.skate/cache/import): path,
                                                    entries, bytes per kind and the size budget (cache.stats)
          cache clear <project>                     Delete the project's import cache (cache.clear); always safe,
                                                    the next imports cook again
          version, --version                        Print the engine version and exit
          help, --help, -h                          Show this help

        <project> is a .skateproject file or the folder containing one. create, sample, validate, pack, export, run, test,
        ai update, online sync-boards, online clear-board, cache stats and cache clear are aliases of the operations
        project.create, project.validate, project.pack, project.export, scene.run, scenario.run,
        project.updateAiFiles, online.syncBoards, online.clearBoard, cache.stats and cache.clear; they print the
        operation's JSON result (validate prints its errors and warnings). See docs/cli.md.
    """.trimIndent()

    fun parse(args: List<String>): CliCommand {
        if (args.isEmpty()) return CliCommand.Help
        val name = args.first()
        val rest = args.drop(1)
        val wantsHelp = name !in HELP_WORDS && rest.any { it in HELP_WORDS }
        return (if (wantsHelp) commandHelp(name, rest) else null) ?: when (name) {
            "help", "--help", "-h" -> CliCommand.Help
            "version", "--version" -> CliCommand.Version.also { parseArgs(name, rest, emptySet()).noPositionals() }
            "create" -> parseCreate(rest)
            "validate" -> CliCommand.Validate(parseArgs(name, rest, emptySet()).positional())
            "pack" -> parseArgs(name, rest, emptySet(), flags = setOf("--stats")).let { CliCommand.Pack(it.positional(), "--stats" in it.flags) }
            "export" -> parseExport(rest)
            "run" -> parseRun(rest)
            "test" -> parseTest(rest)
            "sample" -> parseSample(rest)
            "ops" -> parseOps(rest)
            "ai" -> parseAi(rest)
            "online" -> parseOnline(rest)
            "cache" -> parseCache(rest)
            "op" -> parseOp(rest)
            "batch" -> parseArgs(name, rest, emptySet(), flags = setOf(DRY_RUN)).let {
                if (it.positionals.size != 2) throw CliParseException("'batch' expects <project> <file.jsonl>")
                CliCommand.Batch(it.positionals[0], it.positionals[1], DRY_RUN in it.flags)
            }
            else -> throw CliParseException("Unknown command '$name'")
        }
    }

    private val HELP_WORDS = setOf("--help", "-h")
    private val SUBCOMMAND_GROUPS = setOf("ai", "online", "cache")

    private fun commandHelp(name: String, rest: List<String>): CliCommand.CommandHelp? {
        val sub = rest.firstOrNull()?.takeUnless { it.startsWith("-") }
        val keys = if (name in SUBCOMMAND_GROUPS) listOfNotNull(sub?.let { "$name $it" }, name) else listOf(name)
        val lines = usage.lines()
        for (key in keys) {
            val start = lines.indexOfFirst { it.startsWith("  $key ") || it.startsWith("  $key,") }
            if (start < 0) continue
            val block = lines.drop(start + 1).takeWhile { it.startsWith("   ") }
            val text = (listOf("Usage: skate ${lines[start].trimStart()}") + block).joinToString("\n")
            return CliCommand.CommandHelp(text)
        }
        return null
    }

    private fun parseOps(rest: List<String>): CliCommand.Ops {
        val parsed = parseArgs("ops", rest, setOf("--area", "--grep"))
        val grep = parsed.options["--grep"]
        if (grep == null) parsed.noPositionals()
        val query = grep?.let { (listOf(it) + parsed.positionals).joinToString(" ") }
        if (query != null && OperationSearch.words(query).isEmpty()) throw CliParseException("--grep needs at least one word")
        return CliCommand.Ops(parsed.options["--area"], query)
    }

    private fun parseTest(rest: List<String>): CliCommand.Test {
        val parsed = parseArgs("test", rest, emptySet(), flags = setOf(WINDOWED, UPDATE_BASELINES))
        if (parsed.positionals.isEmpty()) throw CliParseException("'test' expects <project> [<scenario>...]")
        return CliCommand.Test(
            parsed.positionals.first(),
            parsed.positionals.drop(1),
            windowed = WINDOWED in parsed.flags,
            updateBaselines = UPDATE_BASELINES in parsed.flags,
        )
    }

    private fun parseAi(rest: List<String>): CliCommand {
        val sub = rest.firstOrNull() ?: throw CliParseException("'ai' expects a subcommand: ai update <project>")
        if (sub != "update") throw CliParseException("Unknown 'ai' subcommand '$sub' (available: update)")
        val parsed = parseArgs("ai update", rest.drop(1), emptySet(), flags = setOf("--force"))
        return CliCommand.AiUpdate(parsed.positional(), "--force" in parsed.flags)
    }

    private fun parseOnline(rest: List<String>): CliCommand {
        val sub = rest.firstOrNull()
            ?: throw CliParseException("'online' expects a subcommand: online sync-boards|clear-board <project>")
        val args = rest.drop(1)
        return when (sub) {
            "sync-boards" -> CliCommand.OnlineSyncBoards(parseArgs("online $sub", args, emptySet()).positional())
            "clear-board" -> parseClearBoard(parseArgs("online $sub", args, emptySet(), flags = setOf(CONFIRM)))
            else -> throw CliParseException("Unknown 'online' subcommand '$sub' (available: sync-boards, clear-board)")
        }
    }

    private fun parseClearBoard(parsed: Parsed): CliCommand.OnlineClearBoard {
        if (parsed.positionals.size != 2) throw CliParseException("'online clear-board' expects <project> <board>")
        return CliCommand.OnlineClearBoard(parsed.positionals[0], parsed.positionals[1], CONFIRM in parsed.flags)
    }

    private fun parseCache(rest: List<String>): CliCommand {
        val sub = rest.firstOrNull()
            ?: throw CliParseException("'cache' expects a subcommand: cache stats|clear <project>")
        val project = { parseArgs("cache $sub", rest.drop(1), emptySet()).positional() }
        return when (sub) {
            "stats" -> CliCommand.CacheStats(project())
            "clear" -> CliCommand.CacheClear(project())
            else -> throw CliParseException("Unknown 'cache' subcommand '$sub' (available: stats, clear)")
        }
    }

    private fun parseOp(rest: List<String>): CliCommand.Op {
        val id = rest.firstOrNull() ?: throw CliParseException("'op' expects <id> <project> (see 'skate ops')")
        val op = EditorOperations.find(id) ?: throw CliParseException("Unknown operation '$id' (see 'skate ops')")
        var project: String? = null
        var dryRun = false
        val values = linkedMapOf<String, JsonElement>()
        var i = 1
        while (i < rest.size) {
            val arg = rest[i]
            when {
                arg == DRY_RUN -> { dryRun = true; i++ }
                arg.startsWith("--") -> {
                    val param = op.params.firstOrNull { "--${it.name}" == arg } ?: throw CliParseException("Unknown option '$arg' for '$id'")
                    val next = rest.getOrNull(i + 1)
                    if (param.type == OpParamType.BOOL && next != "true" && next != "false") {
                        values[param.name] = JsonPrimitive(true)
                        i++
                    } else {
                        val value = next?.takeUnless { it.startsWith("--") } ?: throw CliParseException("Option $arg requires a value")
                        values[param.name] = flagValue(param, value)
                        i += 2
                    }
                }
                project == null -> { project = arg; i++ }
                else -> throw CliParseException("'op' expects exactly one <project> argument")
            }
        }
        op.params.firstOrNull { it.required && it.name !in values }?.let { throw CliParseException("'$id' requires --${it.name} <value>") }
        return CliCommand.Op(id, project ?: throw CliParseException("'op' expects <id> <project>"), JsonObject(values), dryRun)
    }

    fun flagValue(param: OpParam, value: String): JsonElement = when (param.type) {
        OpParamType.INT -> JsonPrimitive(value.toIntOrNull() ?: throw CliParseException("--${param.name} must be an integer, not '$value'"))
        OpParamType.FLOAT -> JsonPrimitive(value.toDoubleOrNull() ?: throw CliParseException("--${param.name} must be a number, not '$value'"))
        OpParamType.BOOL -> JsonPrimitive(value.toBooleanStrictOrNull() ?: throw CliParseException("--${param.name} must be true or false"))
        OpParamType.JSON -> try {
            Json.parseToJsonElement(value)
        } catch (e: Exception) {
            throw CliParseException("--${param.name} must be JSON: ${e.message?.lineSequence()?.firstOrNull()}")
        }
        OpParamType.STRING, OpParamType.PATH, OpParamType.ENTITY, OpParamType.COMPONENT -> JsonPrimitive(value)
    }

    private fun parseExport(rest: List<String>): CliCommand.Export {
        val parsed = parseArgs("export", rest, setOf("--out", "--target", "--android-sdk"), flags = setOf(BUNDLE))
        val target = parsed.options["--target"]?.let { enumOption<ExportTarget>("--target", it) }
        val bundle = BUNDLE in parsed.flags
        if (bundle && target != ExportTarget.ANDROID) throw CliParseException("$BUNDLE is an Android export: add --target android")
        return CliCommand.Export(parsed.positional(), parsed.required("--out"), target, parsed.options["--android-sdk"], bundle)
    }

    private fun parseSample(rest: List<String>): CliCommand.Sample {
        val parsed = parseArgs("sample", rest, setOf("--dir"))
        val name = if (parsed.positionals.isEmpty()) DEFAULT_SAMPLE else parsed.positional("sample")
        if (name !in SAMPLES) throw CliParseException("Unknown sample '$name' (available: ${SAMPLES.joinToString()})")
        return CliCommand.Sample(parsed.options["--dir"] ?: ".", name)
    }

    private fun parseCreate(rest: List<String>): CliCommand.Create {
        val parsed = parseArgs(
            "create", rest,
            valueOptions = setOf("--dir", "--template", "--physics", "--graphics", "--fps", "--engine-defaults", "--splash"),
            flags = setOf("--ai-files", "--no-ai-files", "--vcs"),
        )
        val o = parsed.options
        val template = o["--template"] ?: EmptyTemplate.ID
        if (TemplateRegistry.get(template) == null) {
            throw CliParseException("Unknown template '$template' (available: ${TemplateRegistry.ids().joinToString()})")
        }
        val settings = NewProjectSettings(
            template = template,
            targetFps = o["--fps"]?.let(::parseFps) ?: 0,
            physicsBackend = o["--physics"]?.let { enumOption<PhysicsBackend>("--physics", it) } ?: PhysicsBackend.BULLET,
            graphicsBackend = o["--graphics"]?.let { enumOption<GraphicsBackend>("--graphics", it) } ?: GraphicsBackend.DEFAULT,
            includeAiFiles = "--no-ai-files" !in parsed.flags,
            splashImage = o["--splash"]?.let { File(it) },
            copyEngineDefaults = when (val mode = o["--engine-defaults"] ?: "copy") {
                "copy" -> true
                "reference" -> false
                else -> throw CliParseException("--engine-defaults must be copy or reference, not '$mode'")
            },
            versionControl = "--vcs" in parsed.flags,
        )
        return CliCommand.Create(parsed.positional("name"), o["--dir"] ?: ".", settings)
    }

    private fun parseFps(value: String): Int {
        if (value.equals("uncapped", ignoreCase = true)) return 0
        val fps = value.toIntOrNull()
        if (fps == null || fps == 0 || !NewProjectSettings.isValidTargetFps(fps)) {
            throw CliParseException("--fps must be 'uncapped' or a number from 15 to 240, not '$value'")
        }
        return fps
    }

    private inline fun <reified E : Enum<E>> enumOption(option: String, value: String): E =
        enumValues<E>().firstOrNull { it.name.equals(value, ignoreCase = true) }
            ?: throw CliParseException("$option must be one of ${enumValues<E>().joinToString("|") { it.name.lowercase() }}, not '$value'")

    private val runOptions = setOf(
        "--scene", "--frames", "--dt", "--input", "--track", "--clients", "--latency", "--loss",
    )

    private fun parseRun(rest: List<String>): CliCommand.Run {
        val parsed = parseArgs("run", rest, runOptions)
        val frames = parsed.checked("--frames", "a positive integer") { it.toIntOrNull()?.takeIf { n -> n > 0 } }
        val dt = parsed.checked("--dt", "a positive number") { it.toFloatOrNull()?.takeIf { v -> v > 0f } }
        val clients = parsed.checked("--clients", "a positive integer") { it.toIntOrNull()?.takeIf { n -> n > 0 } }
        val latency = parsed.checked("--latency", "0 or more milliseconds") { it.toIntOrNull()?.takeIf { n -> n >= 0 } }
        val loss = parsed.checked("--loss", "a number from 0 to 1") { it.toFloatOrNull()?.takeIf { v -> v in 0f..1f } }
        if (clients == null && (latency != null || loss != null)) {
            throw CliParseException("--latency and --loss need --clients")
        }
        val options = parsed.options
        return CliCommand.Run(
            parsed.positional(), options["--scene"], frames ?: DEFAULT_FRAMES, dt ?: DEFAULT_DT,
            options["--input"], options["--track"], clients, latency, loss,
        )
    }

    private fun <T : Any> Parsed.checked(option: String, what: String, read: (String) -> T?): T? =
        options[option]?.let { read(it) ?: throw CliParseException("$option must be $what") }

    private class Parsed(
        val command: String,
        val positionals: List<String>,
        val options: Map<String, String>,
        val flags: Set<String> = emptySet(),
    ) {
        fun positional(label: String = "project"): String {
            if (positionals.size != 1) throw CliParseException("'$command' expects exactly one <$label> argument")
            return positionals[0]
        }

        fun noPositionals() {
            if (positionals.isNotEmpty()) throw CliParseException("'$command' takes no <${positionals.first()}> argument")
        }


        fun required(option: String): String =
            options[option] ?: throw CliParseException("'$command' requires $option <value>")
    }

    private fun parseArgs(command: String, args: List<String>, valueOptions: Set<String>, flags: Set<String> = emptySet()): Parsed {
        val positionals = mutableListOf<String>()
        val options = linkedMapOf<String, String>()
        val setFlags = linkedSetOf<String>()
        var i = 0
        while (i < args.size) {
            val arg = args[i]
            if (arg in flags) {
                setFlags += arg
                i++
            } else if (arg.startsWith("--")) {
                if (arg !in valueOptions) throw CliParseException("Unknown option '$arg' for '$command'")
                val value = args.getOrNull(i + 1)?.takeUnless { it.startsWith("--") }
                    ?: throw CliParseException("Option $arg requires a value")
                options[arg] = value
                i += 2
            } else {
                positionals += arg
                i++
            }
        }
        return Parsed(command, positionals, options, setFlags)
    }
}
