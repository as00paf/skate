package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptDataComponent
import com.pafoid.skate.engine.ecs.components.ScriptDataTypes
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.events.GameplayEvent
import com.pafoid.skate.engine.events.PhysicsEvent
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.modules.HookConflictException
import com.pafoid.skate.engine.modules.HookLedger
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptAction
import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.api.ScriptEvents
import com.pafoid.skate.engine.scripting.api.ScriptHooks
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.api.ScriptLog
import com.pafoid.skate.engine.scripting.api.ScriptScene
import com.pafoid.skate.engine.scripting.api.ScriptSystemContext
import com.pafoid.skate.engine.scripting.api.ScriptTime
import com.pafoid.skate.engine.scripting.host.DisposableScript
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptExecutionException
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptInstantiationException
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.ui.GameOption
import java.io.File
import kotlin.reflect.KClass

/**
 * The project scripts: the `.kts`, `.lua` and `.ts` files of a project's `Code/` folder. Each one runs
 * once, in path order, when [load] is called (project open), and registers hooks through [ScriptHooks] in its
 * `register`. Everything is recorded in [ledger] under the script's path, so [refresh] (the file changed) and
 * [unload] release it; a script that fails disables only itself and releases its entries.
 *
 * Components, action presets and item sets are process-wide and apply at once. Systems, options and event handlers
 * need an engine: they apply on [install] (Play starts, or the exported game starts) under the owner
 * [runOwner] and are released by [uninstall] (Play stops). Not thread-safe: call it from the main thread.
 *
 * @param ledger shared with the project's module (`HookLedger.process`), so ids held by one are refused to the other
 */
class ProjectScripts(
    private val hosts: ScriptHostRegistry,
    private val ledger: HookLedger = HookLedger.process,
    private val services: ScriptServices = ScriptServices(),
    private val onError: (ScriptError) -> Unit = {},
    private val logSink: (LogLevel, String) -> Unit = { _, _ -> },
    private val readSource: (String) -> String? = { path -> File(path).takeIf { it.isFile }?.readText() },
) {
    enum class State { LOADED, FAILED }

    /** A project script's state, its last errors and what it holds (`kind:key`), for `code.status` and the editor. */
    class Status(val path: String, val state: State, val errors: List<ScriptError>, val registrations: List<String>)

    private class Entry(val path: String, val hash: Int) {
        var script: Script? = null
        var errors: List<ScriptError> = emptyList()
        /** Engine registrations made in `register`, applied on each [install]. */
        val onRun = mutableListOf<() -> Unit>()
        val systemNames = mutableSetOf<String>()
        val failed get() = errors.isNotEmpty()
    }

    private class Run(val targets: HookLedger.EngineTargets)

    private val entries = LinkedHashMap<String, Entry>()
    private val bus = ScriptEventBus()
    private var run: Run? = null

    val paths: List<String> get() = entries.keys.toList()

    val isInstalled: Boolean get() = run != null

    /** Loads [paths] (sorted) and drops the scripts no longer listed; a script already loaded with the same text stays. */
    fun load(paths: Collection<String>) {
        val wanted = paths.filter(::isProjectScript).distinct().sorted()
        entries.keys.filter { it !in wanted }.forEach(::unload)
        wanted.forEach { path ->
            val text = readSource(path)
            val current = entries[path]
            if (current != null && text != null && current.hash == text.hashCode()) return@forEach
            if (current != null) unload(path)
            load(path, text)
        }
    }

    /** Reloads every script whose file changed or disappeared; returns the paths reloaded. */
    fun refresh(): List<String> = entries.values.toList().mapNotNull { entry ->
        val text = readSource(entry.path)
        when {
            text == null -> entry.path.also { unload(it) }
            text.hashCode() == entry.hash -> null
            else -> entry.path.also {
                unload(it)
                load(it, text)
                logSink(LogLevel.INFO, "[$it] Reloaded")
            }
        }
    }

    /** Releases everything [path] registered and forgets it. */
    fun unload(path: String) {
        val entry = entries.remove(path) ?: return
        release(entry)
    }

    /** Releases every script. */
    fun unloadAll() = entries.keys.toList().forEach(::unload)

    /** Applies the scripts' systems, options and event handlers to [engine] (Play starts). */
    fun install(engine: Engine) = install(HookLedger.EngineTargets.of(engine))

    fun install(targets: HookLedger.EngineTargets) {
        if (run != null) uninstall()
        run = Run(targets)
        entries.values.forEach(::installOne)
    }

    /** Removes what [install] applied (Play stops). */
    fun uninstall() {
        run ?: return
        entries.keys.forEach { ledger.release(runOwner(it)) }
        run = null
    }

    fun status(): List<Status> = entries.values.map { e ->
        Status(e.path, if (e.failed) State.FAILED else State.LOADED, e.errors, ledger.entries(e.path) + ledger.entries(runOwner(e.path)))
    }

    private fun load(path: String, text: String?) {
        val entry = Entry(path, text?.hashCode() ?: 0)
        entries[path] = entry
        if (text == null) return fail(entry, listOf(ScriptError(path, null, null, "Script file not found")))
        val host = hosts.hostFor(path) ?: return fail(entry, listOf(ScriptError(path, null, null, "No script host for '$path'")))
        val result = try {
            host.reload(ScriptSource(path, text))
        } catch (t: Throwable) {
            ScriptLoadResult.Failure(listOf(errorFrom(path, t)))
        }
        val script = when (result) {
            is ScriptLoadResult.Failure -> return fail(entry, result.errors)
            is ScriptLoadResult.Success -> try {
                result.factory.instantiate()
            } catch (e: ScriptInstantiationException) {
                return fail(entry, e.errors)
            } catch (t: Throwable) {
                return fail(entry, listOf(errorFrom(path, t)))
            }
        }
        entry.script = script
        ledger.record(path) { script.onRegister(RegisterHooks(entry)) }.onFailure { t ->
            return fail(entry, listOf(errorFrom(path, t)))
        }
        installOne(entry)
    }

    private fun installOne(entry: Entry) {
        val run = run ?: return
        if (entry.failed || entry.onRun.isEmpty()) return
        ledger.record(runOwner(entry.path), run.targets) { entry.onRun.forEach { it() } }
            .onFailure { fail(entry, listOf(errorFrom(entry.path, it))) }
    }

    private fun release(entry: Entry) {
        ledger.release(runOwner(entry.path))
        ledger.release(entry.path)
        bus.removeOwner(entry)
        entry.onRun.clear()
        (entry.script as? DisposableScript)?.let { runCatching { it.dispose() } }
        entry.script = null
    }

    private fun fail(entry: Entry, errors: List<ScriptError>) {
        release(entry)
        entry.errors = errors
        errors.forEach {
            logSink(LogLevel.ERROR, it.toString())
            onError(it)
        }
    }

    /** A failure inside a running hook (a system, a handler, an option): disables the script and releases it. */
    private fun failAtRun(entry: Entry, t: Throwable) {
        if (entries[entry.path] !== entry || entry.failed) return
        fail(entry, listOf(errorFrom(entry.path, t)))
    }

    private fun log(path: String) = object : ScriptLog {
        override fun info(message: String) = logSink(LogLevel.INFO, "[$path] $message")
        override fun warn(message: String) = logSink(LogLevel.WARN, "[$path] $message")
        override fun error(message: String) = logSink(LogLevel.ERROR, "[$path] $message")
    }

    private fun events(entry: Entry) = object : ScriptEvents {
        override fun on(name: String, handler: (Any?) -> Unit) = bus.on(entry, name, handler)
        override fun emit(name: String, payload: Any?) = bus.emit(name, payload) { owner, t ->
            entries.values.firstOrNull { it === owner }?.let { failAtRun(it, t) }
        }
    }

    /** The hooks one script's `register` gets. A refused call returns false and warns; it never aborts the others. */
    private inner class RegisterHooks(private val entry: Entry) : ScriptHooks {
        private val path = entry.path
        private val log = log(path)

        private inline fun attempt(what: String, block: () -> Unit): Boolean = try {
            block()
            true
        } catch (e: HookConflictException) {
            log.warn(e.message ?: what)
            false
        } catch (e: IllegalArgumentException) {
            log.warn("$what: ${e.message}")
            false
        }

        override fun component(type: String, fields: Map<String, Any?>, replicated: List<String>): Boolean =
            attempt("component '$type'") {
                val typeId = ScriptDataTypes.typeIdOf(type)
                val synced = replicated.map { it.toString() }
                require(synced.all { it in fields.keys }) {
                    "replicated fields ${synced.filter { it !in fields.keys }} are not fields of '$type'"
                }
                ledger.claimExternal(
                    "component", typeId, null, ScriptDataTypes.isRegistered(type),
                    apply = {
                        require(ScriptDataTypes.register(type, fields.toMap())) { "already registered" }
                        ReplicatedFields.register(type, fields.keys, synced)
                    },
                    undo = {
                        ScriptDataTypes.unregister(type)
                        ReplicatedFields.unregister(type)
                    },
                )
            }

        override fun system(name: String, requires: List<String>, phase: String, update: (ScriptSystemContext, Float) -> Unit) =
            attempt("system '$name'") {
                require(name.isNotBlank()) { "a system needs a name" }
                require(entry.systemNames.add(name)) { "this script already registers a system '$name'" }
                val systemPhase = phaseOf(phase)
                val required = requires.map { it.toString() }
                entry.onRun += {
                    attempt("system '$name'") {
                        val system = ProjectScriptSystem(name, required, systemPhase, update, services, log, events(entry)) { failAtRun(entry, it) }
                        ledger.system(system, ScriptDataTypes.PREFIX + name)
                    }
                }
            }

        override fun actionPreset(id: String, actions: List<ScriptAction>): Boolean = attempt("action preset '$id'") {
            val definitions = actions.map { a ->
                val bindings = a.keys.map { ActionBinding.Key(int(it)) } +
                    a.buttons.map { ActionBinding.GamepadButton(int(it)) } +
                    a.axes.map { ActionBinding.GamepadAxis(int(it)) }
                ActionDefinition(a.id, InputContext.GAMEPLAY, "Project", defaults = bindings)
            }
            ledger.actionPreset(id) { map -> definitions.forEach { if (map.definition(it.id) == null) map.define(it) } }
        }

        override fun itemSet(id: String, paths: List<String>): Boolean = attempt("item set '$id'") {
            ledger.itemSet(id, paths.map { it.toString() })
        }

        override fun option(id: String, values: List<String>, default: String, labelKey: String, onChange: (String) -> Unit) =
            attempt("option '$id'") {
                val option = GameOption(id, values.map { it.toString() }, default, { value -> "$labelKey.$value" }) { value ->
                    try {
                        onChange(value)
                    } catch (t: Throwable) {
                        failAtRun(entry, t)
                    }
                }
                entry.onRun += { attempt("option '$id'") { ledger.option(option) } }
            }

        override fun on(event: String, handler: (Any?) -> Unit) {
            val guarded: (Any?) -> Unit = { payload ->
                try {
                    handler(payload)
                } catch (t: Throwable) {
                    failAtRun(entry, t)
                }
            }
            bus.on(entry, event, guarded)
            entry.onRun += {
                GameplayEventBindings.types.forEach { type ->
                    @Suppress("UNCHECKED_CAST")
                    ledger.on(type as KClass<GameplayEvent>) { e ->
                        val (name, payload) = GameplayEventBindings.scriptEventOf(e, services.facadeEnv) ?: return@on
                        if (name == event) guarded(payload)
                    }
                }
                PhysicsEventBindings.types.forEach { type ->
                    @Suppress("UNCHECKED_CAST")
                    ledger.on(type as KClass<PhysicsEvent>) { e ->
                        val (name, payload) = PhysicsEventBindings.scriptEventOf(e, services.facadeEnv) ?: return@on
                        if (name == event) guarded(payload)
                    }
                }
            }
        }
    }

    companion object {
        /** The owner of a script's per-engine registrations in the ledger. */
        fun runOwner(path: String) = "$path#run"

        /** True for a project script source: `.kts`, `.lua` or `.ts` (plain `.js` too, as for entity scripts). */
        fun isProjectScript(path: String) = path.substringAfterLast('.', "").lowercase() in ScriptLanguage.ALL_EXTENSIONS

        /** The project scripts under [codeDir] (`Code/`), sorted by path; `.kt` files are the module, not scripts. */
        fun discover(codeDir: File): List<String> =
            codeDir.takeIf { it.isDirectory }?.walkTopDown()?.filter { it.isFile && isProjectScript(it.name) }
                ?.map { it.path }?.sorted()?.toList().orEmpty()

        internal fun phaseOf(phase: String): SystemPhase = when (phase.lowercase().replace("_", "")) {
            "update", "" -> SystemPhase.UPDATE
            "fixedupdate", "fixed" -> SystemPhase.FIXED_UPDATE
            "lateupdate", "late" -> SystemPhase.LATE_UPDATE
            else -> throw IllegalArgumentException("unknown phase '$phase' (update, fixedUpdate or lateUpdate)")
        }

        private fun int(v: Any?): Int = (v as? Number)?.toInt() ?: throw IllegalArgumentException("'$v' is not a number")

        internal fun errorFrom(path: String, t: Throwable): ScriptError {
            generateSequence(t) { it.cause }.filterIsInstance<ScriptExecutionException>().firstOrNull()?.let {
                return ScriptError(path, it.line, null, it.message ?: "Script error", t)
            }
            val fileName = File(path).name
            val line = generateSequence(t) { it.cause }
                .flatMap { it.stackTrace.asSequence() }
                .firstOrNull { it.fileName == fileName }?.lineNumber?.takeIf { it > 0 }
            return ScriptError(path, line, null, t.message ?: t.javaClass.simpleName, t)
        }
    }
}

/**
 * A system a project script registered ([ScriptHooks.system]): each frame (or fixed step) it calls the script with
 * the entities that have every required component. An exception stops it and reports through [onFailure].
 */
internal class ProjectScriptSystem(
    val scriptName: String,
    private val requires: List<String>,
    override val phase: SystemPhase,
    private val body: (ScriptSystemContext, Float) -> Unit,
    private val services: ScriptServices,
    private val log: ScriptLog,
    private val events: ScriptEvents,
    private val onFailure: (Throwable) -> Unit,
) : System() {
    private val typeIds = requires.map { ScriptDataTypes.typeIdOf(it) }
    private val time = ScriptTimeImpl { fixedTimeStep }

    /** `ctx.scene.destroy` queues here; the entities go once the body has run, so its entity list stays valid. */
    private val destroyQueue = EntityDestroyQueue({ scene }, log::error)

    override val displayName: String get() = "Script: $scriptName"

    override val randomStreamName: String get() = "script.system.$scriptName"

    override fun update(dt: Float) = step(dt)

    override fun fixedUpdate(fixedDt: Float) = step(fixedDt)

    private fun step(dt: Float) {
        time.deltaTime = dt
        time.elapsed += dt
        val env = services.facadeEnv
        val matching = scene.getAllChildren().filter(::matches).map { ScriptEntityImpl(it, env) }
        val sceneApi = ScriptSceneImpl(
            { scene }, services.scenes, destroyQueue::request, env, services.spawner, log::warn,
            ScriptPreloads(services.preloader, { ready -> if (enabled) guarded(ready) }, log::warn),
        )
        val context = Context(matching, sceneApi, time, services.input, log, events)
        guarded { body(context, dt) }
    }

    private fun guarded(block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            enabled = false
            onFailure(t)
        }
        destroyQueue.flush()
    }

    /** Every requirement is a script component of that type, or a facade of that name (`RigidBody`, `Health`). */
    private fun matches(go: GameObject): Boolean = requires.indices.all { i ->
        go.components.any { it is ScriptDataComponent && it.enabled && it.typeId == typeIds[i] } ||
            ScriptFacades.create(requires[i], go, services.facadeEnv) != null
    }

    private class Context(
        override val entities: List<ScriptEntity>,
        override val scene: ScriptScene,
        override val time: ScriptTime,
        override val input: ScriptInput,
        override val log: ScriptLog,
        override val events: ScriptEvents,
    ) : ScriptSystemContext
}
