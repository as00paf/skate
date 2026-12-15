package com.pafoid.skate.engine.scripting.modules

import com.pafoid.skate.engine.assets.serialization.MissingComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.EcsChanges
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.modules.EngineHooks
import com.pafoid.skate.engine.modules.GameModule
import com.pafoid.skate.engine.modules.HookConflictException
import com.pafoid.skate.engine.modules.HookLedger
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptModule
import com.pafoid.skate.engine.ui.GameOption
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.File
import kotlin.reflect.KClass

/**
 * Owns a project's loaded game module (its `Code/` folder).
 *
 * - [compile] runs the compiler (any thread; callers keep it off the UI thread). [apply] swaps the result in and
 *   runs on the main thread, between two frames: a failed compile keeps the old module running.
 * - The module's `register` runs when it loads (project open), so edit mode knows its component types; `install`
 *   runs per engine in [startPlay] and is released in [stopPlay]. Module systems never run in edit mode.
 * - A reload encodes the open scenes' module components to JSON with the old serializers, releases the old module,
 *   registers the new one (and installs it when playing), then decodes the JSON with the new serializers in place:
 *   fields that still exist keep their values, a type that is gone becomes a [MissingComponent], and a
 *   [MissingComponent] whose type is back is restored. Nothing keeps a class of the old loader.
 * - Errors never escape: compile errors, a throwing `register`/`install`, event handler or system go to [onError]
 *   with the module file and line. A throwing system is disabled until the next reload or Play.
 *
 * Callers drop undo entries when [LoadResult.Loaded.replaced] is not 0 (they hold old module instances).
 */
class ProjectModuleHost(
    val projectDir: File,
    private val serializer: Serializer,
    private val onError: (ScriptError) -> Unit,
    private val compiler: ProjectCodeCompiler = ProjectCodeCompiler(),
    private val loader: ModuleLoader = JvmModuleLoader,
    private val ledger: HookLedger = HookLedger.process,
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

    private class Module(val classLoader: ClassLoader, val module: GameModule, val entry: String, val key: String, val jar: File?)

    private val owner = "${projectDir.name}/$CODE_DIR"
    private val playOwner = "$owner (Play)"

    private var current: Module? = null
    private var playEngine: Engine? = null

    /** Binary name of the loaded module's entry point; null when no module is loaded. */
    val entry: String? get() = current?.entry

    /** Cache key of the loaded module. */
    val key: String? get() = current?.key

    val isPlaying: Boolean get() = playEngine != null

    /** Errors of the last [apply] that did not load (cleared by the next load). */
    var lastErrors: List<ScriptError> = emptyList()
        private set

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
    fun apply(result: CodeCompileResult, scenes: List<Scene>): LoadResult = when (result) {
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

    /** Loads module [artifact] (a jar, or a dex on Android) whose entry point is [entry]; the export's path. */
    fun apply(artifact: ByteArray, entry: String, key: String, scenes: List<Scene>): LoadResult = load(artifact, entry, key, scenes, null)

    private fun load(artifact: ByteArray, entry: String, key: String, scenes: List<Scene>, jar: File?): LoadResult {
        if (current?.key == key) return LoadResult.Unchanged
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
        playEngine?.let { install(next, it) }
        lastErrors = emptyList()
        return LoadResult.Loaded(entry, key, restoreComponents(saved))
    }

    /** Releases the module: its components become [MissingComponent]s. */
    fun unload(scenes: List<Scene>): LoadResult {
        val old = current ?: return LoadResult.Unchanged
        val saved = saveComponents(scenes, old.classLoader)
        releaseOld()
        current = null
        lastErrors = emptyList()
        return LoadResult.Unloaded(restoreComponents(saved))
    }

    /** Runs the module's `install` on [engine] (editor Play start, exported game). */
    fun startPlay(engine: Engine) {
        if (playEngine != null) stopPlay()
        playEngine = engine
        current?.let { install(it, engine) }
    }

    /** Releases what `install` registered: systems (destroyed), options, event handlers. */
    fun stopPlay() {
        ledger.release(playOwner)
        playEngine = null
    }

    /** Releases everything (project close). */
    fun close() {
        stopPlay()
        ledger.release(owner)
        current = null
    }

    private fun fail(errors: List<ScriptError>): LoadResult {
        lastErrors = errors
        errors.forEach(onError)
        return LoadResult.Failed(errors)
    }

    private fun releaseOld() {
        ledger.release(playOwner)
        ledger.release(owner)
    }

    /** The new module failed to register: the old one comes back as it was. */
    private fun registerAgain(old: Module) {
        ledger.register(owner, old.module).exceptionOrNull()?.let { onError(errorOf(it, old.classLoader, "${old.entry}.register failed")) }
        playEngine?.let { install(old, it) }
    }

    private fun install(loaded: Module, engine: Engine) {
        val targets = HookLedger.EngineTargets.of(engine)
        val hooks = GuardedEngineHooks(loaded, engine.systemManager)
        ledger.record(playOwner, targets) { loaded.module.install(engine, hooks) }
            .exceptionOrNull()?.let { onError(errorOf(it, loaded.classLoader, "${loaded.entry}.install failed")) }
    }

    /** [EngineHooks] for module code: systems run guarded, handlers report instead of throwing. */
    private inner class GuardedEngineHooks(private val loaded: Module, private val systems: SystemManager) : EngineHooks {
        override fun system(system: System) {
            val type = system::class
            systems.systems.firstOrNull { (it as? GuardedSystem)?.inner?.let { inner -> inner::class == type } ?: (it::class == type) }
                ?.let { throw HookConflictException("system", type.java.name, playOwner, if (it is GuardedSystem) playOwner else HookConflictException.ENGINE) }
            val guarded = GuardedSystem(system) { failed, phase, error ->
                onError(errorOf(error, loaded.classLoader, "${failed.displayName}.$phase failed; the system is disabled until the next reload or Play"))
            }
            system.randomService = systems.random
            systems.addSystem(guarded)
            ledger.track("system", type.java.name) {
                systems.removeSystem(guarded)
                guarded.destroy()
            }
        }

        override fun option(option: GameOption) = ledger.option(option)

        override fun <E : Event> on(type: KClass<E>, handler: (E) -> Unit) = ledger.on(type) { event ->
            try {
                handler(event)
            } catch (e: Throwable) {
                onError(errorOf(e, loaded.classLoader, "Handler for ${type.simpleName} failed"))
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

    private companion object {
        const val TYPE_KEY = "type"
    }
}
