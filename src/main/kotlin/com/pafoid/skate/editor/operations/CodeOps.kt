package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.modules.HookLedger
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.modules.CODE_DIR
import com.pafoid.skate.engine.scripting.modules.CodeCompileResult
import com.pafoid.skate.engine.scripting.modules.ProjectModuleHost
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File

/**
 * The project's game code (`Code/`): building the game module and reading what it
 * registered. A headless session loads the module at project open; [build] recompiles it now and swaps it in, as the
 * editor's watcher does.
 */
object CodeOps {
    val build = object : Operation<Unit>(
        "code.build",
        "Compiles the game module (Code/**/*.kt) now and loads it; returns ok, key, entry, errors (path, line, column, message) and millis. Fails (non-zero exit in the CLI) when the code does not compile or load",
        OpKind.FILE,
    ) {
        override fun parse(args: OpArgs) = Unit

        override fun run(session: EditorSession, args: Unit): OpResult {
            val host = session.moduleHost ?: throw OpFailure("This session does not host the game module")
            val root = host.projectDir
            val (outcome, loadErrors) = session.collectModuleErrors {
                val compiled = host.compile()
                compiled to host.apply(compiled, session.scenes)
            }
            val (compiled, loaded) = outcome
            val errors = when (compiled) {
                is CodeCompileResult.Failure -> compiled.errors
                else -> (loaded as? ProjectModuleHost.LoadResult.Failed)?.errors ?: loadErrors
            }.distinct()
            val ok = errors.isEmpty()
            session.codeErrors = errors
            val data = buildJsonObject {
                put("ok", ok)
                put("key", host.key?.takeIf { ok })
                put("entry", host.entry?.takeIf { ok })
                when (compiled) {
                    is CodeCompileResult.Success -> {
                        put("cached", compiled.cached)
                        put("millis", compiled.millis)
                        if (compiled.warnings.isNotEmpty()) put("warnings", errorsJson(compiled.warnings, root))
                    }
                    is CodeCompileResult.Failure -> put("millis", compiled.millis)
                    CodeCompileResult.NoCode -> {
                        put("millis", 0)
                        put("note", "No $CODE_DIR/**/*.kt: the project has no game module")
                    }
                }
                (loaded as? ProjectModuleHost.LoadResult.Loaded)?.let { put("replacedComponents", it.replaced) }
                put("errors", errorsJson(errors, root))
            }
            return OpResult.Ok(data, hasErrors = !ok)
        }
    }

    val status = object : Operation<Unit>(
        "code.status",
        "The state of Code/: ok, the loaded game module (key, entry, last build errors, errors and failed systems of the last run), what it registered (components, presets, item sets, prediction models; systems, options and event handlers while it plays) and the project scripts (.kts, .lua, .ts) with their state (loaded or failed), errors and registrations. Project scripts changed on disk load again first",
        OpKind.QUERY,
    ) {
        override fun parse(args: OpArgs) = Unit

        override fun run(session: EditorSession, args: Unit): OpResult {
            val host = session.moduleHost
            val root = host?.projectDir ?: session.projectFile.parentFile
            // The files now, as the editor's watcher keeps them: a script edited since the last call loads again.
            host?.refreshScripts()
            val status = host?.status()
            val moduleErrors = (session.codeErrors + status?.moduleErrors.orEmpty()).distinct()
            val scriptErrors = status?.scripts.orEmpty().flatMap { it.errors }
            return OpResult.Ok(buildJsonObject {
                put("ok", moduleErrors.isEmpty() && scriptErrors.isEmpty() && status?.runErrors.isNullOrEmpty())
                putJsonObject("module") {
                    put("loaded", host?.entry != null)
                    put("key", host?.key)
                    put("entry", host?.entry)
                    put("playing", host?.isPlaying == true)
                    put("lastErrors", errorsJson(moduleErrors, root))
                    put("runErrors", errorsJson(status?.runErrors.orEmpty(), root))
                    put("failedSystems", strings(status?.failedSystems.orEmpty()))
                }
                putJsonObject("registered") { registered(host?.let { moduleEntries(it) }.orEmpty()) }
                putJsonArray("projectScripts") {
                    status?.scripts.orEmpty().sortedBy { it.path }.forEach { script ->
                        add(buildJsonObject {
                            put("path", QueryOps.projectPath(script.path, root))
                            put("state", script.state.name.lowercase())
                            put("errors", errorsJson(script.errors, root))
                            put("registrations", strings(script.registrations))
                        })
                    }
                }
            })
        }
    }

    private fun strings(values: List<String>): JsonArray = buildJsonArray { values.forEach { add(JsonPrimitive(it)) } }

    /**
     * Errors that stop `scene.run`: the module's build ([EditorSession.codeErrors], the host's last errors) and the
     * project scripts that fail to load, after reloading those changed on disk.
     */
    fun loadErrors(session: EditorSession): List<ScriptError> {
        val host = session.moduleHost ?: return session.codeErrors
        host.refreshScripts()
        return (session.codeErrors + host.loadErrors).distinct()
    }

    /** `kind:key` entries the module's ledger owners hold (`<project>/Code` and, while playing, `<project>/Code (Play)`). */
    private fun moduleEntries(host: ProjectModuleHost): List<String> {
        val owner = "${host.projectDir.name}/$CODE_DIR"
        val ledger = HookLedger.process
        return ledger.owners.filter { it == owner || it == "$owner (Play)" }.flatMap(ledger::entries)
    }

    private val KINDS = linkedMapOf(
        "component" to "components",
        "system" to "systems",
        "action preset" to "actionPresets",
        "item set" to "itemSets",
        "prediction model" to "predictionModels",
        "option" to "options",
        "event" to "eventHandlers",
    )

    private fun JsonObjectBuilder.registered(entries: List<String>) {
        val byKind = entries.groupBy({ it.substringBefore(':') }, { it.substringAfter(':') })
        KINDS.forEach { (kind, key) -> put(key, buildJsonArray { byKind[kind].orEmpty().forEach { add(JsonPrimitive(it)) } }) }
    }

    /** `[{path, line, column, message}]`, paths relative to [root]. */
    fun errorsJson(errors: List<ScriptError>, root: File): JsonArray = buildJsonArray {
        errors.forEach { e ->
            add(buildJsonObject {
                put("path", QueryOps.projectPath(e.path, root))
                put("line", e.line?.let(::JsonPrimitive) ?: JsonNull)
                put("column", e.column?.let(::JsonPrimitive) ?: JsonNull)
                put("message", e.message)
            })
        }
    }

    val all: List<Operation<*>> = listOf(build, status)
}
