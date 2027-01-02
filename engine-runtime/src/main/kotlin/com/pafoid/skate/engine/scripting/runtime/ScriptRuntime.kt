package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.systems.DEFAULT_FIXED_TIME_STEP
import com.pafoid.skate.engine.events.AnimationEvent
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.events.GameplayEvent
import com.pafoid.skate.engine.events.NoiseEvent
import com.pafoid.skate.engine.events.PhysicsEvent
import com.pafoid.skate.engine.scripting.api.NoScriptAchievements
import com.pafoid.skate.engine.scripting.api.NoScriptControls
import com.pafoid.skate.engine.scripting.api.NoScriptCurrency
import com.pafoid.skate.engine.scripting.api.NoScriptQuests
import com.pafoid.skate.engine.scripting.api.NoScriptShop
import com.pafoid.skate.engine.scripting.api.NoScriptSkills
import com.pafoid.skate.engine.scripting.api.NoScriptWeapons
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptAnimationEvents
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.api.ScriptControls
import com.pafoid.skate.engine.scripting.api.ScriptEvents
import com.pafoid.skate.engine.scripting.api.ScriptLog
import com.pafoid.skate.engine.scripting.api.ScriptParameter
import com.pafoid.skate.engine.scripting.api.ScriptParameters
import com.pafoid.skate.engine.scripting.api.ScriptSaveEvents
import com.pafoid.skate.engine.scripting.api.ScriptUiEvents
import com.pafoid.skate.engine.scripting.api.ScriptWeapons
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptInstantiationException
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import org.joml.Vector3f
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger

/** Published when a script fails to compile or throws. The editor console shows `path:line`. */
class ScriptErrorEvent(val error: ScriptError) : Event("ScriptError")

/**
 * Published when the script at [path] is loaded again: of the errors reported for it, only [remaining] (those of other
 * objects with the same script) still hold. Errors of the new source follow as [ScriptErrorEvent]s.
 */
class ScriptReloadEvent(val path: String, val remaining: List<ScriptError>) : Event("ScriptReload")

/**
 * A failing script is disabled and reported; others keep running. Host `load`/`reload` run on [compileExecutor];
 * a later [update] instantiates the script and calls `onCreate` on the caller's thread.
 */
@Suppress("LongParameterList")
class ScriptRuntime(
    private val hosts: ScriptHostRegistry,
    private val services: ScriptServices = ScriptServices(),
    private val sceneRoot: () -> GameObject,
    private val onError: (ScriptError) -> Unit = {},
    private val logSink: (LogLevel, String) -> Unit = { _, _ -> },
    private val readSource: (String) -> String? = { path -> File(path).takeIf { it.isFile }?.readText() },
    fixedDeltaTime: () -> Float = { DEFAULT_FIXED_TIME_STEP },
    private val reloadCheckInterval: Float = 0.5f,
    private val compileExecutor: Executor = Executor(Runnable::run),
    private val clock: () -> Long = System::nanoTime,
    private val onReload: (path: String, remaining: List<ScriptError>) -> Unit = { _, _ -> },
    /** Changes when the source of a path does, and costs less than reading it; the source itself by default. */
    sourceStamp: (String) -> Any? = readSource,
    /** Where the hot reload compares stamps and reads what changed. */
    checkExecutor: Executor = Executor(Runnable::run),
    /** False when sources cannot change (an exported game): the hot reload then never looks at them. */
    private val watchesSources: () -> Boolean = { true },
) {
    private class Compiled(val instance: Instance, val generation: Int, val reload: Boolean, val result: ScriptLoadResult)

    private class Instance(val component: ScriptComponent) {
        var script: Script? = null
        var context: ScriptContext? = null
        var failed = false
        var errors: List<ScriptError> = emptyList()
        var sourceHash = 0

        /** Parameters the source declares; their defaults fill `ctx.properties`. */
        var parameters: List<ScriptParameter> = emptyList()
        var reloads = 0
        var compiling = false

        /** [clock] time the first compile started; a slow one is announced in the console. */
        var compileStarted = 0L
        var announced = false

        /** Bumped per compile request; a result from an older request is dropped. */
        var generation = 0
        var input: ScriptInputScope? = null
        var controls: GameScriptControls? = null
        val state = mutableMapOf<String, Any?>()
        val live get() = script != null && !failed

        fun releaseInput() {
            input?.releaseContexts()
            input = null
            controls?.release()
            controls = null
        }
    }

    private val instances = LinkedHashMap<ScriptComponent, Instance>()
    private val eventBus = ScriptEventBus()
    private val time = ScriptTimeImpl(fixedStep = fixedDeltaTime)
    private var sinceReloadCheck = 0f
    private val watch = ScriptSourceWatch(sourceStamp, readSource, checkExecutor)
    private val compiled = ConcurrentLinkedQueue<Compiled>()
    private val precompiling = AtomicInteger()

    /** Entities scripts asked to destroy this frame; removed once every script has run. */
    private val pendingDestroy = EntityDestroyQueue(sceneRoot) { logSink(LogLevel.ERROR, it) }

    /** Engine events for the scripts' handlers ([post]), sent at the next [update]. */
    private val engineEvents = ConcurrentLinkedQueue<Pair<String, Any?>>()

    private val controlAnswers = ConcurrentLinkedQueue<() -> Unit>()

    /** Replay and preload callbacks, run before the scripts' next update. */
    private val lateAnswers = ConcurrentLinkedQueue<() -> Unit>()

    /** Contact callbacks ([PhysicsEventBindings]) for the scripts of an entity, sent after [engineEvents]. */
    private val entityCalls = ConcurrentLinkedQueue<EntityCall>()

    /** True while a script's `onCreate` runs: its `ctx.events.emit` calls go to [createEvents]. */
    private var inOnCreate = false

    /**
     * Events emitted in `onCreate`, held until no script of the scene still waits for its first `onCreate`
     * ([flushCreateEvents]), so a script created later in the same frame (or once its compile ends) receives them.
     */
    private val createEvents = mutableListOf<() -> Unit>()

    val isCompiling: Boolean get() = precompiling.get() > 0 || instances.values.any { it.compiling }

    /** Warms the hosts' caches for [paths] on [compileExecutor]; results and errors are discarded. */
    fun precompile(paths: Collection<String>) {
        val jobs = paths.distinct().mapNotNull { path -> hosts.hostFor(path)?.let { path to it } }
        jobs.forEach { (path, host) ->
            precompiling.incrementAndGet()
            try {
                compileExecutor.execute {
                    try {
                        runCatching { readSource(path)?.let { host.load(ScriptSource(path, it)) } }
                    } finally {
                        precompiling.decrementAndGet()
                    }
                }
            } catch (_: Throwable) {
                precompiling.decrementAndGet()
            }
        }
    }

    /**
     * Compiles the scripts of [components] without running any; true once each has compiled or failed to. The next
     * [update] then starts them all, in order.
     */
    fun load(components: List<ScriptComponent>): Boolean {
        createMissing(components)
        announceSlowCompiles()
        return instances.values.none { it.compiling && it.script == null && !hasResult(it) }
    }

    private fun hasResult(instance: Instance): Boolean =
        compiled.any { it.instance === instance && it.generation == instance.generation }

    private fun createMissing(components: List<ScriptComponent>): List<ScriptComponent> {
        val active = components.filter { it.enabled && it.path.isNotBlank() && it.gameObject != null }
        active.forEach { component ->
            val instance = instances.getOrPut(component) { Instance(component) }
            if (instance.script == null && !instance.failed && !instance.compiling) create(instance)
        }
        return active
    }

    /**
     * One fixed step of [dt] seconds, before physics takes it: `onFixedUpdate` of every script [update] has started.
     * Entities it destroys go at the next [update].
     */
    fun fixedUpdate(components: List<ScriptComponent>, dt: Float) {
        time.deltaTime = dt
        components.filter { it.enabled && it.gameObject != null }
            .forEach { call(instances[it]) { script, ctx -> script.onFixedUpdate(ctx, dt) } }
    }

    fun update(components: List<ScriptComponent>, dt: Float) {
        dropRemoved(components)
        time.deltaTime = dt
        time.elapsed += dt

        val active = createMissing(components)

        if (watchesSources()) checkForChanges(active, dt)

        applyCompiled()
        flushCreateEvents()
        announceSlowCompiles()
        sendEngineEvents()

        active.forEach { call(instances[it]) { script, ctx -> script.onUpdate(ctx, dt) } }
        flushDestroyed()
    }

    /**
     * Queues an engine event the scripts receive ([GameplayEventBindings], [ScriptAnimationEvents],
     * [PhysicsEventBindings]) for their handlers, called at the next [update] before the scripts update; events with
     * no binding are ignored.
     */
    fun post(event: Event) {
        val mapped = when (event) {
            is AnimationEvent -> animationEventOf(event, services.facadeEnv)
            is GameplayEvent -> scriptEventOf(event, services.facadeEnv)
            is PhysicsEvent -> PhysicsEventBindings.scriptPhysicsEventOf(event, services.facadeEnv)?.let {
                entityCalls.addAll(it.calls)
                it.name to it.payload
            }
            else -> SkillEventBindings.scriptEventOf(event, services.facadeEnv)
        }
        mapped?.let(engineEvents::add)
    }

    /** Queues the script event [name] (e.g. [ScriptSaveEvents.LOADED]) with [payload], sent like [post]. */
    fun postScriptEvent(name: String, payload: Any? = null) {
        engineEvents.add(name to payload)
    }

    /** Queues [ScriptUiEvents.CLICKED] for the clicked [button], sent like [post]. */
    fun postUiClick(button: GameObject) {
        engineEvents.add(uiClickOf(button, services.facadeEnv))
    }

    /** Queues [ScriptUiEvents.FOCUS_CHANGED] (focus moved [from] one widget [to] another; null for none), sent like [post]. */
    fun postUiFocus(from: GameObject?, to: GameObject?) {
        if (from === to) return
        engineEvents.add(uiFocusChangeOf(from, to, services.facadeEnv))
    }

    /** Queues [ScriptUiEvents.HOVER_CHANGED] (the pointer went [from] one widget [to] another), sent like [post]. */
    fun postUiHover(from: GameObject?, to: GameObject?) {
        engineEvents.add(uiHoverChangeOf(from, to, services.facadeEnv))
    }

    /**
     * Calls the handlers of the queued engine events and nothing else: the game is paused, so scripts neither update
     * nor start, and their time stands still.
     */
    fun sendEvents() {
        sendEngineEvents()
        flushDestroyed()
    }

    /** Queues [ScriptUiEvents.TEXT_SUBMITTED] for the text input [input] holding [text], sent like [post]. */
    fun postUiTextSubmit(input: GameObject, text: String) {
        engineEvents.add(uiTextSubmitOf(input, text, services.facadeEnv))
    }

    /** Queues [ScriptUiEvents.VALUE_CHANGED]: the player moved [slider] to [value]. Sent like [post]. */
    fun postUiSliderChange(slider: GameObject, value: Float) {
        engineEvents.add(uiSliderChangeOf(slider, value, services.facadeEnv))
    }

    /** A handler that throws disables its own script. */
    private fun sendEngineEvents() {
        while (true) (controlAnswers.poll() ?: break)()
        repeat(lateAnswers.size) { lateAnswers.poll()?.invoke() }
        while (true) {
            val (name, payload) = engineEvents.poll() ?: break
            eventBus.emit(name, payload) { owner, t ->
                instances.values.firstOrNull { it === owner }?.let { fail(it, errorFrom(it.component.path, t)) }
            }
        }
        while (true) {
            val entityCall = entityCalls.poll() ?: return
            instances.values.filter { it.component.enabled && it.component.gameObject === entityCall.target }
                .forEach { call(it, entityCall.invoke) }
        }
    }

    private fun requestDestroy(go: GameObject): Boolean = pendingDestroy.request(go)

    private fun flushDestroyed() = pendingDestroy.flush()

    /** The scripts' `ctx.leaderboards` calls not answered yet. */
    val pendingOnline = PendingOnlineCalls()

    /** Destroys every script (play stopped); reverse creation order. */
    fun stop() {
        instances.values.reversed().forEach { destroy(it) }
        instances.clear()
        compiled.clear()
        pendingDestroy.clear()
        engineEvents.clear()
        controlAnswers.clear()
        lateAnswers.clear()
        entityCalls.clear()
        createEvents.clear()
        eventBus.clear()
        pendingOnline.forget()
        watch.clear()
        fixedSources.clear()
        time.elapsed = 0f
    }

    private fun dropRemoved(components: List<ScriptComponent>) {
        val present = components.toHashSet()
        instances.keys.filter { it !in present }.reversed().forEach { key ->
            instances.remove(key)?.let { destroy(it) }
        }
    }

    private fun create(instance: Instance) {
        val path = instance.component.path
        val text = readNow(path)
            ?: return fail(instance, ScriptError(path, null, null, "Script file not found"))
        instance.sourceHash = text.hashCode()
        instance.parameters = parametersOf(path, text)
        instance.compileStarted = clock()
        instance.announced = false
        compile(instance, text, reload = false)
    }

    /**
     * A cold compile (the first Play of a new project) can take seconds, during which the object does nothing: say so
     * in the console once it has taken [SLOW_COMPILE_NS], so it never looks like a silent failure.
     */
    private fun announceSlowCompiles() {
        instances.values.forEach { instance ->
            if (!instance.compiling || instance.announced || instance.script != null) return@forEach
            if (clock() - instance.compileStarted < SLOW_COMPILE_NS) return@forEach
            instance.announced = true
            logSink(LogLevel.INFO, "[${instance.component.path}] Compiling... the script starts when it is ready")
        }
    }

    private fun compile(instance: Instance, text: String, reload: Boolean) {
        val path = instance.component.path
        val host = hosts.hostFor(path)
        if (host == null) {
            val error = ScriptError(path, null, null, "No script host for '$path'")
            if (reload) reportErrors(instance, listOf(error)) else fail(instance, error)
            return
        }
        val generation = ++instance.generation
        instance.compiling = true
        val source = ScriptSource(path, text)
        try {
            compileExecutor.execute {
                val result = try {
                    if (reload) host.reload(source) else host.load(source)
                } catch (t: Throwable) {
                    ScriptLoadResult.Failure(listOf(errorFrom(path, t)))
                }
                compiled.add(Compiled(instance, generation, reload, result))
            }
        } catch (t: Throwable) {
            instance.compiling = false
            if (reload) reportErrors(instance, listOf(errorFrom(path, t))) else fail(instance, errorFrom(path, t))
        }
    }

    private fun applyCompiled() {
        while (true) {
            val done = compiled.poll() ?: return
            val instance = done.instance
            if (instances[instance.component] !== instance || done.generation != instance.generation) continue
            instance.compiling = false
            if (done.reload) {
                reload(instance, done.result)
            } else {
                val script = instantiate(instance, done.result) ?: continue
                instance.script = script
                instance.context = buildContext(instance.component)
                if (instance.announced) {
                    val seconds = (clock() - instance.compileStarted) / 1e9
                    logSink(LogLevel.INFO, "[${instance.component.path}] Compiled in ${"%.1f".format(Locale.ROOT, seconds)} s, running")
                }
                callOnCreate(instance)
            }
        }
    }

    private fun callOnCreate(instance: Instance) {
        inOnCreate = true
        try {
            call(instance) { s, ctx -> s.onCreate(ctx) }
        } finally {
            inOnCreate = false
        }
    }

    /** Sends the [createEvents] once every script of the scene has run its first `onCreate` (or failed). */
    private fun flushCreateEvents() {
        if (createEvents.isEmpty()) return
        if (instances.values.any { it.compiling && it.script == null && !it.failed }) return
        val held = createEvents.toList()
        createEvents.clear()
        held.forEach { it() }
    }

    /**
     * Compiles again every script whose path passes [filter], although its source did not change: what it compiles
     * against did (the game module). Running scripts reload as on a source edit; failed ones get another chance; a
     * first compile in flight starts over, so it never instantiates against the old module.
     */
    fun recompile(filter: (String) -> Boolean = { true }) {
        instances.values.toList().forEach { instance ->
            val path = instance.component.path
            if (!filter(path)) return@forEach
            val text = readNow(path) ?: return@forEach
            when {
                instance.script != null || instance.failed -> {
                    instance.sourceHash = text.hashCode()
                    instance.parameters = ScriptParameters.parse(text)
                    compile(instance, text, reload = true)
                }
                instance.compiling -> compile(instance, text, reload = false)
            }
        }
    }

    private fun readNow(path: String): String? = if (watchesSources()) watch.read(path) else fixed(path)?.text

    private fun parametersOf(path: String, text: String): List<ScriptParameter> =
        fixedSources[path]?.takeIf { it.text === text }?.parameters ?: ScriptParameters.parse(text)

    /** A source that cannot change. Many entities of a scene run the same script. */
    private class FixedSource(val text: String) {
        val parameters: List<ScriptParameter> by lazy { ScriptParameters.parse(text) }
    }

    private val fixedSources = HashMap<String, FixedSource>()

    private fun fixed(path: String): FixedSource? =
        fixedSources[path] ?: readSource(path)?.let { FixedSource(it) }?.also { fixedSources[path] = it }

    private fun checkForChanges(active: List<ScriptComponent>, dt: Float) {
        sinceReloadCheck += dt
        val due = sinceReloadCheck >= reloadCheckInterval
        var changed = watch.collect()
        if (due) {
            sinceReloadCheck = 0f
            watch.check(active.mapTo(HashSet()) { it.path })
            changed = watch.collect() || changed
        }
        if (changed || due) reloadChanged(active)
    }

    /** Hot reload: swap in the recompiled script; on any error the running script is kept. */
    private fun reloadChanged(active: List<ScriptComponent>) {
        active.forEach { component ->
            val instance = instances[component] ?: return@forEach
            if (instance.script == null && !instance.failed) return@forEach
            val text = watch.textOf(component.path) ?: return@forEach
            if (text.hashCode() == instance.sourceHash) return@forEach
            instance.sourceHash = text.hashCode()
            instance.parameters = ScriptParameters.parse(text)
            compile(instance, text, reload = true)
        }
    }

    private fun reload(instance: Instance, result: ScriptLoadResult) {
        val replacement = instantiate(instance, result, markFailed = false) ?: return
        val old = instance.script
        val oldContext = instance.context
        if (old != null && oldContext != null) {
            try {
                old.onDestroy(oldContext)
            } catch (t: Throwable) {
                reportErrors(instance, listOf(errorFrom(instance.component.path, t)))
            }
        }
        dropErrors(instance)
        eventBus.removeOwner(instance)
        instance.releaseInput()
        instance.script = replacement
        instance.failed = false
        instance.reloads++
        instance.context = buildContext(instance.component)
        logSink(LogLevel.INFO, "[${instance.component.path}] Reloaded")
        callOnCreate(instance)
    }

    private fun instantiate(instance: Instance, result: ScriptLoadResult, markFailed: Boolean = true): Script? {
        val path = instance.component.path
        val errors = when (result) {
            is ScriptLoadResult.Failure -> result.errors
            is ScriptLoadResult.Success -> try {
                return result.factory.instantiate()
            } catch (e: ScriptInstantiationException) {
                e.errors
            } catch (t: Throwable) {
                listOf(errorFrom(path, t))
            }
        }
        if (markFailed) {
            fail(instance, errors)
        } else {
            dropErrors(instance)
            reportErrors(instance, errors)
        }
        return null
    }

    private fun dropErrors(instance: Instance) {
        val path = instance.component.path
        instance.errors = emptyList()
        onReload(path, instances.values.filter { it.component.path == path }.flatMap { it.errors })
    }

    private fun destroy(instance: Instance) {
        if (instance.live) call(instance) { script, ctx -> script.onDestroy(ctx) }
        eventBus.removeOwner(instance)
        instance.releaseInput()
        instance.script = null
    }

    private fun call(instance: Instance?, block: (Script, ScriptContext) -> Unit) {
        if (instance == null || !instance.live) return
        val script = instance.script ?: return
        val ctx = instance.context ?: return
        try {
            block(script, ctx)
        } catch (t: Throwable) {
            fail(instance, errorFrom(instance.component.path, t))
        }
    }

    private fun fail(instance: Instance, error: ScriptError) = fail(instance, listOf(error))

    private fun fail(instance: Instance, errors: List<ScriptError>) {
        instance.failed = true
        instance.releaseInput()
        reportErrors(instance, errors)
    }

    private fun reportErrors(instance: Instance, errors: List<ScriptError>) {
        instance.errors += errors
        errors.forEach {
            logSink(LogLevel.ERROR, it.toString())
            onError(it)
        }
    }

    private fun errorFrom(path: String, t: Throwable): ScriptError {
        val fileName = File(path).name
        val line = generateSequence(t) { it.cause }
            .flatMap { it.stackTrace.asSequence() }
            .firstOrNull { it.fileName == fileName }?.lineNumber?.takeIf { it > 0 }
        return ScriptError(path, line, null, t.message ?: t.javaClass.simpleName, t)
    }

    private fun buildContext(component: ScriptComponent): ScriptContext {
        val path = component.path
        val gameObject = checkNotNull(component.gameObject) { "script '$path' is not on an object" }
        val entity = ScriptEntityImpl(gameObject, services.facadeEnv)
        val owner = checkNotNull(instances[component]) { "script '$path' has no instance" }
        val log = object : ScriptLog {
            override fun info(message: String) = logSink(LogLevel.INFO, "[$path] $message")
            override fun warn(message: String) = logSink(LogLevel.WARN, "[$path] $message")
            override fun error(message: String) = logSink(LogLevel.ERROR, "[$path] $message")
        }
        val events = object : ScriptEvents {
            override fun on(name: String, handler: (Any?) -> Unit) = eventBus.on(owner, name, handler)
            override fun emit(name: String, payload: Any?) {
                val send = { eventBus.emit(name, payload) { _, t -> fail(owner, errorFrom(path, t)) } }
                if (inOnCreate) createEvents.add(send) else send()
            }

            override fun publishNoise(position: Vector3f, loudness: Float) {
                if (!position.isFinite() || !loudness.isFinite() || loudness <= 0f) return
                services.noise(NoiseEvent(Vector3f(position), loudness, component.gameObject))
            }
        }
        val input = ScriptInputScope(services.input, services.inputContexts, "script:$path", services.projectContext).also { owner.input = it }
        lateinit var built: ScriptContext
        val later: (() -> Unit) -> Unit = { block -> lateAnswers.add { callback(owner, built, block) } }
        val leaderboards =
            GameScriptLeaderboards(
                services.leaderboards, { block -> callback(owner, built, block) }, log::warn, pendingOnline,
            )
        built = ScriptContextImpl(
            entity = entity,
            scene = ScriptSceneImpl(
                sceneRoot, services.scenes, ::requestDestroy, services.facadeEnv, services.spawner, log::warn,
                ScriptPreloads(services.preloader, later, log::warn),
            ),
            input = input,
            physics = services.physics,
            events = events,
            time = time,
            log = log,
            properties = ScriptParameters.resolve(owner.parameters, component.properties),
            state = owner.state,
            reloadCount = owner.reloads,
            random = ScriptRandomImpl(services.random, path),
            saves = GameScriptSaves(services.saves, sceneRoot, log::warn, services.saveData.values),
            navigation = services.navigation,
            game = GameScriptGame(services.game, log::warn),
            leaderboards = leaderboards,
            achievements = services.achievements?.let { GameScriptAchievements(it, events::on) }
                ?: NoScriptAchievements,
            quests = services.quests?.let { GameScriptQuests(it, events::on) } ?: NoScriptQuests,
            currency = services.currency?.let { GameScriptCurrency(it, events::on) } ?: NoScriptCurrency,
            shop = services.shops?.let { shops ->
                services.items?.let { GameScriptShop(shops, it, gameObject, events::on, log::warn) }
            } ?: NoScriptShop,
            weapons = weaponsOf(gameObject, events, log),
            skills = services.skills?.let { GameScriptSkills(gameObject, it, events::on, log::warn) } ?: NoScriptSkills,
            controls = controlsOf(owner, { built }, log::warn),
            replay = GameScriptReplay(services.replay, later, log::warn),
            stats = GameScriptStats(gameObject, events::on, log::warn),
            net = GameScriptNet(
                services.net, input, services.facadeEnv, { block -> callback(owner, built, block) }, log::warn,
            ),
        )
        return built
    }

    private fun weaponsOf(owner: GameObject, events: ScriptEvents, log: ScriptLog): ScriptWeapons =
        services.weapons?.let {
            GameScriptWeapons(owner, it, services.items, services.publish, events::on, log::warn)
        } ?: NoScriptWeapons

    private fun controlsOf(owner: Instance, context: () -> ScriptContext, warn: (String) -> Unit): ScriptControls {
        val controls = services.controls?.let {
            GameScriptControls(it, { block -> controlAnswers.add { callback(owner, context(), block) } }, warn)
        }
        owner.controls = controls
        return controls ?: NoScriptControls
    }

    /**
     * Runs a late callback (a leaderboard answer, a net message) of [owner] made through [context]; dropped once the
     * script was destroyed, failed or reloaded since. An exception it throws fails the script with its file and line.
     */
    private fun callback(owner: Instance, context: ScriptContext, block: () -> Unit) {
        if (!owner.live || owner.context !== context) return
        try {
            block()
        } catch (t: Throwable) {
            fail(owner, errorFrom(owner.component.path, t))
        }
    }
}

private const val SLOW_COMPILE_NS = 1_000_000_000L

/**
 * Entities scripts asked to destroy, removed by [flush] once the scripts of the frame have run (never while they
 * iterate the scene). Each is detached and destroyed with its children; a component failing to destroy is reported
 * through [onError], never thrown.
 */
internal class EntityDestroyQueue(private val root: () -> GameObject, private val onError: (String) -> Unit) {
    private val pending = LinkedHashSet<GameObject>()

    /** Queues [go]; false when it is the scene root or not in the running scene. */
    fun request(go: GameObject): Boolean {
        if (!inScene(go, root())) return false
        pending.add(go)
        return true
    }

    fun flush() {
        if (pending.isEmpty()) return
        val sceneRoot = root()
        val batch = pending.toList()
        pending.clear()
        batch.forEach { go ->
            if (!inScene(go, sceneRoot)) return@forEach
            go.parent?.removeChild(go)
            destroyTree(go)
        }
    }

    fun clear() = pending.clear()

    private fun inScene(go: GameObject, root: GameObject) =
        go !== root && generateSequence(go.parent) { it.parent }.any { it === root }

    private fun destroyTree(go: GameObject) {
        go.children.toList().forEach(::destroyTree)
        try {
            go.destroy()
        } catch (t: Throwable) {
            onError("Destroying '${go.name}' failed: ${t.message ?: t.javaClass.simpleName}")
        }
    }
}
