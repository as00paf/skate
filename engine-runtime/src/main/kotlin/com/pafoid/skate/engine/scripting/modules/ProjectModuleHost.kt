package com.pafoid.skate.engine.scripting.modules

import com.pafoid.skate.engine.assets.serialization.MissingComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.EcsChanges
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.systems.SCRIPT_CACHE_DIR
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemErrorAction
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.SystemStage
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.modules.EngineHooks
import com.pafoid.skate.engine.modules.GameModule
import com.pafoid.skate.engine.modules.HookConflictException
import com.pafoid.skate.engine.modules.HookLedger
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LazyScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptModule
import com.pafoid.skate.engine.scripting.runtime.ProjectScripts
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.ui.GameOption
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.reflect.KClass

/**
 * Owns a project's loaded game module (its `Code/` folder).
 *
 * - [compile] runs the compiler (any thread; callers keep it off the UI thread). [apply] swaps the result in and
 *   runs on the main thread, between two frames: a failed compile keeps the old module running.
 * - The module's `register` runs when it loads (project open), so edit mode knows its component types; `install`
 *   runs per engine in [startPlay] and is released in [stopPlay]. Module systems never run in edit mode.
 * - A Play may span several engines (the host and the clients of `scene.run --clients`): [joinPlay] installs the
 *   module on one more engine, each under its own owner, and [stopPlay] with an engine releases only that one. The
 *   same [GameModule] instance gets one `install` per engine; a reload installs the new module on every engine.
 *   The project scripts install on the engine of [startPlay] only.
 * - A reload encodes the open scenes' module components to JSON with the old serializers, releases the old module,
 *   registers the new one (and installs it when playing), then decodes the JSON with the new serializers in place:
 *   fields that still exist keep their values, a type that is gone becomes a [MissingComponent], and a
 *   [MissingComponent] whose type is back is restored. Nothing keeps a class of the old loader.
 * - Errors never escape: compile errors, a throwing `register`/`install`, event handler or system go to [onError]
 *   with the module file and line. A throwing system is disabled until the next reload or Play: module systems are
 *   added with `SystemManager.addSystem(onError)`, unwrapped, so `getSystem<T>()` and `runsAfter`/`runsBefore` see
 *   their type.
 * - [status] is the state of the whole `Code/` folder (module, its errors, its systems that failed in Play, the
 *   project scripts) for `code.status` and the editor; [loadErrors] is what stops a Play (`scene.run`).
 *
 * - The project scripts ([ProjectScripts]: `Code/**/*.kts`, `.lua`, `.ts`) share [ledger] with the module. Every
 *   [apply] (project open, then each `Code/` change) loads them after the module's `register`: a changed script is
 *   reloaded and its registrations replaced, a removed one is released, an unchanged one stays. They are installed
 *   and uninstalled with the module in [startPlay] and [stopPlay]. A new module reloads the Kotlin scripts, which
 *   compile against it. Script errors go to [onError] with the script's file and line; warnings (a refused id) to
 *   [scriptLog].
 *
 * Callers drop undo entries when [LoadResult.Loaded.replaced] is not 0 (they hold old module instances).
 *
 * @param scriptHosts the hosts project scripts run in; null: Kotlin (compiled against the module), Lua and the
 *   platform's discovered hosts (TypeScript on the desktop)
 */
class ProjectModuleHost(
    val projectDir: File,
    private val serializer: Serializer,
    private val onError: (ScriptError) -> Unit,
    private val compiler: ProjectCodeCompiler = ProjectCodeCompiler(),
    private val loader: ModuleLoader = JvmModuleLoader,
    private val ledger: HookLedger = HookLedger.process,
    scriptHosts: ScriptHostRegistry? = null,
    scriptServices: ScriptServices = ScriptServices(),
    private val scriptLog: (LogLevel, String) -> Unit = { _, _ -> },
) {
    sealed interface LoadResult {
        /** [replaced]: module components swapped to the new classes (or restored from [MissingComponent]). */
        data class Loaded(val entry: String, val key: String, val replaced: Int) : LoadResult

        /** The same module is already loaded. */
        data object Unchanged : LoadResult

        /** Nothing changed: the previous module (if any) keeps running. */
        data class Failed(val errors: List<ScriptError>) : LoadResult

        /** `Code/` has no `.kt` left: the module was released and its components became [MissingComponent]s. */
        data class Unloaded(val replaced: Int) : LoadResult
    }

    /**
     * The state of `Code/`: the loaded module ([entry], [key]; null without one), the errors of its last build
     * ([moduleErrors]), what failed while it played ([runErrors]: systems, event handlers; [failedSystems]: binary
     * names of the systems that were disabled) and the project [scripts].
     */
    class CodeStatus(
        val entry: String?,
        val key: String?,
        val moduleErrors: List<ScriptError>,
        val runErrors: List<ScriptError>,
        val failedSystems: List<String>,
        val scripts: List<ProjectScripts.Status>,
    ) {
        /** The module's build errors and the errors of every failed script: Play must not start on them. */
        val loadErrors: List<ScriptError> get() = moduleErrors + scripts.flatMap { it.errors }

        /** Every current error: [loadErrors] then [runErrors]. */
        val errors: List<ScriptError> get() = loadErrors + runErrors

        val ok: Boolean get() = errors.isEmpty()
    }

    private class Module(val classLoader: ClassLoader, val module: GameModule, val entry: String, val key: String, val jar: File?)

    private val owner = "${projectDir.name}/$CODE_DIR"
    private val playOwner = "$owner (Play)"

    private var current: Module? = null

    /** The engines the module plays on, each with its ledger owner; the first is the one of [startPlay]. */
    private val plays = LinkedHashMap<Engine, String>()
    private var scriptEngine: Engine? = null
    private var joined = 0

    private val codeDir = File(projectDir, CODE_DIR)

    /** The project scripts of `Code/`; [ProjectScripts.status] is what `code.status` and the editor show. */
    val scripts: ProjectScripts = ProjectScripts(
        scriptHosts ?: defaultScriptHosts(),
        ledger,
        scriptServices,
        onError = { onError(it) },
        logSink = { level, message -> scriptLog(level, message) },
    )

    /** Binary name of the loaded module's entry point; null when no module is loaded. */
    val entry: String? get() = current?.entry

    /** Cache key of the loaded module. */
    val key: String? get() = current?.key

    val isPlaying: Boolean get() = plays.isNotEmpty()

    /** The engines the module is installed on, [startPlay]'s first. */
    val playEngines: List<Engine> get() = plays.keys.toList()

    /** Errors of the last [apply] that did not load (cleared by the next load, or by an apply that finds it loaded). */
    var lastErrors: List<ScriptError> = emptyList()
        private set

    private val runErrors = ArrayList<ScriptError>()
    private val failedSystems = ArrayList<String>()

    /** Module systems installed in the current Play, to tell a conflict with the module from one with the engine. */
    private val moduleSystems: MutableSet<System> = Collections.newSetFromMap(IdentityHashMap())

    /** The state of `Code/` now; see [CodeStatus]. */
    fun status(): CodeStatus = CodeStatus(entry, key, lastErrors, runErrors.toList(), failedSystems.toList(), scripts.status())

    /** Errors that must stop a Play: the module's last build and the failed project scripts ([CodeStatus.loadErrors]). */
    val loadErrors: List<ScriptError> get() = lastErrors + scripts.status().flatMap { it.errors }

    /**
     * The module Kotlin scripts compile against (`ScriptingSystem.gameModule`); null without a module, or for one
     * loaded from bytes (an exported game, whose scripts are precompiled).
     */
    val scriptModule: ScriptModule?
        get() = current?.let { m -> m.jar?.let { ScriptModule(it, m.key, m.classLoader) } }

    /** The loaded module's class loader: tests check that nothing keeps an older one. */
    internal val classLoader: ClassLoader? get() = current?.classLoader

    /** Compiles `Code/` (or reads the cache). Safe on any thread. */
    fun compile(): CodeCompileResult = compiler.compile(projectDir)

    /** [compile] then [apply]: the project-open path when the caller is already off the frame (CLI, tests). */
    fun load(scenes: List<Scene>): LoadResult = apply(compile(), scenes)

    /** Swaps [result] in on the main thread; [scenes] are every open scene whose module components must follow. */
    fun apply(result: CodeCompileResult, scenes: List<Scene>): LoadResult {
        val loaded = when (result) {
            is CodeCompileResult.Failure -> fail(result.errors)
            is CodeCompileResult.NoCode -> unload(scenes)
            is CodeCompileResult.Success -> {
                val bytes = runCatching { result.jar.readBytes() }
                bytes.fold(
                    onSuccess = { load(it, result.entry, result.key, scenes, result.jar) },
                    onFailure = { fail(listOf(ScriptError(CODE_DIR, null, null, "Cannot read ${result.jar}: ${it.message}", it))) },
                )
            }
        }
        // A new module (or none): Kotlin scripts compiled against the old one compile again.
        if (loaded is LoadResult.Loaded || loaded is LoadResult.Unloaded) {
            scripts.paths.filter(::isKotlinScript).forEach(scripts::unload)
        }
        refreshScripts()
        return loaded
    }

    /**
     * Loads the project scripts of `Code/` after the module's `register` (also done by every [apply]): new and
     * changed scripts (re)load and replace their registrations, removed ones are released. Main thread.
     */
    fun refreshScripts() {
        scripts.load(ProjectScripts.discover(codeDir))
    }

    /** Loads module [artifact] (a jar, or a dex on Android) whose entry point is [entry]; the export's path. */
    fun apply(artifact: ByteArray, entry: String, key: String, scenes: List<Scene>): LoadResult = load(artifact, entry, key, scenes, null)

    private fun load(artifact: ByteArray, entry: String, key: String, scenes: List<Scene>, jar: File?): LoadResult {
        if (current?.key == key) {
            // A rebuild back to the loaded sources: the failed build in between is gone.
            lastErrors = emptyList()
            return LoadResult.Unchanged
        }
        val next = try {
            val classLoader = loader.load(artifact)
            Module(classLoader, instantiateModule(classLoader, entry), entry, key, jar)
        } catch (e: Throwable) {
            return fail(listOf(errorOf(e, null, "Cannot load $entry")))
        }
        val old = current
        val saved = saveComponents(scenes, old?.classLoader)
        releaseOld()
        val registered = ledger.register(owner, next.module)
        registered.exceptionOrNull()?.let { error ->
            old?.let(::registerAgain)
            return fail(listOf(errorOf(error, next.classLoader, "${next.entry}.register failed")))
        }
        current = next
        clearRunErrors()
        installAll(next)
        lastErrors = emptyList()
        return LoadResult.Loaded(entry, key, restoreComponents(saved))
    }

    /** Releases the module: its components become [MissingComponent]s. */
    fun unload(scenes: List<Scene>): LoadResult {
        val old = current ?: return LoadResult.Unchanged.also { lastErrors = emptyList() }
        val saved = saveComponents(scenes, old.classLoader)
        releaseOld()
        current = null
        lastErrors = emptyList()
        return LoadResult.Unloaded(restoreComponents(saved))
    }

    /**
     * Starts a Play on [engine] (editor Play start, exported game, a run's host): stops the current one, runs the
     * module's `install` on [engine] and installs the project scripts there.
     */
    fun startPlay(engine: Engine) {
        if (isPlaying) stopPlay()
        clearRunErrors()
        joined = 0
        plays[engine] = playOwner
        scriptEngine = engine
        current?.let { install(it, engine, playOwner) }
        scripts.install(engine)
    }

    /**
     * Adds [engine] to the current Play (a client of `scene.run --clients`): the module's `install` runs on it too,
     * under its own owner; the project scripts stay on the engine of [startPlay]. Starts a Play on [engine] when
     * none runs; does nothing when [engine] already plays.
     */
    fun joinPlay(engine: Engine) {
        if (!isPlaying) return startPlay(engine)
        if (engine in plays) return
        val joinedOwner = "$owner (Play ${++joined})"
        plays[engine] = joinedOwner
        current?.let { install(it, engine, joinedOwner) }
    }

    /** Releases what `install` registered on every engine: systems (destroyed), options, event handlers. */
    fun stopPlay() {
        scripts.uninstall()
        plays.values.forEach(ledger::release)
        plays.clear()
        scriptEngine = null
    }

    /**
     * Releases what `install` registered on [engine] only; the other engines keep playing. The engine of
     * [startPlay] also uninstalls the project scripts. Does nothing for an engine that does not play.
     */
    fun stopPlay(engine: Engine) {
        val owner = plays.remove(engine) ?: return
        if (engine === scriptEngine) {
            scripts.uninstall()
            scriptEngine = null
        }
        ledger.release(owner)
    }

    /** Releases everything (project close). */
    fun close() {
        stopPlay()
        scripts.unloadAll()
        ledger.release(owner)
        current = null
    }

    private fun fail(errors: List<ScriptError>): LoadResult {
        lastErrors = errors
        errors.forEach(onError)
        return LoadResult.Failed(errors)
    }

    private fun clearRunErrors() {
        runErrors.clear()
        failedSystems.clear()
    }

    /** An error of the module while it plays: reported, and kept for [status] until the next Play or reload. */
    private fun runError(error: ScriptError) {
        runErrors += error
        onError(error)
    }

    private fun releaseOld() {
        plays.values.forEach(ledger::release)
        ledger.release(owner)
    }

    /** The new module failed to register: the old one comes back as it was. */
    private fun registerAgain(old: Module) {
        ledger.register(owner, old.module).exceptionOrNull()?.let { onError(errorOf(it, old.classLoader, "${old.entry}.register failed")) }
        installAll(old)
    }

    private fun installAll(loaded: Module) = plays.forEach { (engine, owner) -> install(loaded, engine, owner) }

    private fun install(loaded: Module, engine: Engine, engineOwner: String) {
        val targets = HookLedger.EngineTargets.of(engine)
        val hooks = GuardedEngineHooks(loaded, engine.systemManager, engineOwner)
        ledger.record(engineOwner, targets) { loaded.module.install(engine, hooks) }
            .exceptionOrNull()?.let { onError(errorOf(it, loaded.classLoader, "${loaded.entry}.install failed")) }
    }

    /**
     * [EngineHooks] for module code: systems run as themselves with an error hook (the first exception disables
     * one), handlers report instead of throwing.
     */
    private inner class GuardedEngineHooks(
        private val loaded: Module,
        private val systems: SystemManager,
        private val engineOwner: String,
    ) : EngineHooks {
        override fun system(system: System) {
            val type = system::class
            systems.systems.firstOrNull { it::class == type }?.let {
                val holder = if (it in moduleSystems) engineOwner else HookConflictException.ENGINE
                throw HookConflictException("system", type.java.name, engineOwner, holder)
            }
            systems.addSystem(system, onError = { failed, stage, error ->
                if (stage != SystemStage.DESTROY) failedSystems += failed::class.java.name
                runError(errorOf(error, loaded.classLoader, "${failed.displayName}.${stage.callName} failed; the system is disabled until the next reload or Play"))
                SystemErrorAction.DISABLE
            })
            moduleSystems += system
            ledger.track("system", type.java.name) {
                moduleSystems -= system
                systems.removeSystem(system)
                // Always reached, even after a failure, so the system can free what it holds.
                runCatching { system.destroy() }.onFailure {
                    runError(errorOf(it, loaded.classLoader, "${system.displayName}.destroy failed"))
                }
            }
        }

        override fun option(option: GameOption) = ledger.option(option)

        override fun <E : Event> on(type: KClass<E>, handler: (E) -> Unit) = ledger.on(type) { event ->
            try {
                handler(event)
            } catch (e: Throwable) {
                runError(errorOf(e, loaded.classLoader, "Handler for ${type.simpleName} failed"))
            }
        }
    }

    private class Saved(val owner: GameObject, val component: Component, val json: JsonObject)

    private val componentSerializer = PolymorphicSerializer(Component::class)

    /** JSON of every component of [oldLoader]'s classes, and of every [MissingComponent] (it may come back). */
    private fun saveComponents(scenes: List<Scene>, oldLoader: ClassLoader?): List<Saved> {
        val out = ArrayList<Saved>()
        scenes.forEach { scene ->
            walk(scene) { go ->
                go.components.forEach { c ->
                    when {
                        c is MissingComponent -> out += Saved(go, c, JsonObject(mapOf(TYPE_KEY to JsonPrimitive(c.typeName)) + c.rawJson))
                        oldLoader != null && c.javaClass.classLoader === oldLoader -> out += Saved(go, c, encode(c))
                    }
                }
            }
        }
        return out
    }

    private fun encode(c: Component): JsonObject = try {
        serializer.json.encodeToJsonElement(componentSerializer, c).jsonObject
    } catch (e: Throwable) {
        onError(errorOf(e, c.javaClass.classLoader, "Cannot save ${c.javaClass.name} for the reload; its fields are reset"))
        JsonObject(mapOf(TYPE_KEY to JsonPrimitive(c.javaClass.name)))
    }

    /** Decodes [saved] with the current serializers and swaps each component in place; returns how many changed. */
    private fun restoreComponents(saved: List<Saved>): Int {
        var replaced = 0
        saved.forEach { s ->
            val restored = decode(s.json)
            // A MissingComponent whose type is still unknown stays as it is.
            if (s.component is MissingComponent && restored is MissingComponent) return@forEach
            val index = s.owner.components.indexOfFirst { it === s.component }
            if (index < 0) return@forEach
            restored.uId = s.component.uId
            s.owner.components[index] = restored
            s.component.gameObject = null
            restored.init(s.owner)
            replaced++
        }
        if (replaced > 0) EcsChanges.touch()
        return replaced
    }

    private fun decode(json: JsonObject): Component = try {
        serializer.json.decodeFromJsonElement(componentSerializer, json)
    } catch (e: Throwable) {
        val typeName = (json[TYPE_KEY] as? JsonPrimitive)?.content ?: "?"
        onError(errorOf(e, current?.classLoader, "Cannot restore $typeName after the reload; it is kept as a missing component"))
        MissingComponent(typeName, JsonObject(json - TYPE_KEY))
    }

    private fun walk(go: GameObject, visit: (GameObject) -> Unit) {
        visit(go)
        go.children.forEach { walk(it, visit) }
    }

    /** [what] with the file and line of the first stack frame in a class of [moduleLoader]. */
    private fun errorOf(error: Throwable, moduleLoader: ClassLoader?, what: String): ScriptError {
        val frame = moduleLoader?.let { l ->
            generateSequence(error) { it.cause }.flatMap { it.stackTrace.asSequence() }.firstOrNull { definedBy(l, it.className) }
        }
        val path = frame?.fileName?.let(::sourcePath) ?: CODE_DIR
        return ScriptError(path, frame?.lineNumber?.takeIf { it > 0 }, null, "$what: ${error.message ?: error.javaClass.simpleName}", error)
    }

    /** `Code/…/<fileName>` relative to the project; the first match in path order. */
    private fun sourcePath(fileName: String): String {
        val code = File(projectDir, CODE_DIR)
        val match = code.walkTopDown().filter { it.isFile && it.name == fileName }.map { it.relativeTo(projectDir).invariantSeparatorsPath }.sorted().firstOrNull()
        return match ?: "$CODE_DIR/$fileName"
    }

    private fun isKotlinScript(path: String) = path.substringAfterLast('.', "").lowercase() in ScriptLanguage.KOTLIN.extensions

    /** Kotlin compiles against the loaded module ([scriptModule]); built on the first `.kts` script. */
    private fun defaultScriptHosts() = ScriptHostRegistry().apply {
        register(LazyScriptHost(ScriptLanguage.KOTLIN) { KotlinScriptHost(cacheDir = { File(projectDir, SCRIPT_CACHE_DIR) }, module = { scriptModule }) })
        register(LuaScriptHost())
        registerDiscovered(onError = { scriptLog(LogLevel.WARN, "Script host unavailable: ${it.message}") })
    }

    private companion object {
        const val TYPE_KEY = "type"
    }
}
