package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.events.AnimationEvent
import com.pafoid.skate.engine.events.SceneAction
import com.pafoid.skate.engine.gameplay.achievements.AchievementUnlocked
import com.pafoid.skate.engine.gameplay.quests.QuestCompleted
import com.pafoid.skate.engine.gameplay.stats.StatChanged
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.scripting.api.ScriptAchievementEvents
import com.pafoid.skate.engine.scripting.api.ScriptQuestEvents
import com.pafoid.skate.engine.scripting.api.ScriptSaveEvents
import com.pafoid.skate.engine.scripting.api.ScriptStatChange
import com.pafoid.skate.engine.scripting.api.ScriptStatEvents
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LazyScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.PrecompiledKotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptModule
import com.pafoid.skate.engine.scripting.runtime.GameplayEventBindings
import com.pafoid.skate.engine.scripting.runtime.NetFieldSync
import com.pafoid.skate.engine.scripting.runtime.NetScriptEvents
import com.pafoid.skate.engine.scripting.runtime.OnlineAnswers
import com.pafoid.skate.engine.scripting.runtime.PhysicsEventBindings
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import com.pafoid.skate.engine.scripting.runtime.ScriptGameControls
import com.pafoid.skate.engine.scripting.runtime.ScriptReloadEvent
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptSceneSwitcher
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.scripting.runtime.SkillEventBindings
import com.pafoid.skate.engine.ui.UiButtonClicked
import com.pafoid.skate.engine.ui.UiFocusChanged
import com.pafoid.skate.engine.ui.UiHoverChanged
import com.pafoid.skate.engine.ui.UiSliderChanged
import com.pafoid.skate.engine.ui.UiTextSubmitted
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

@Suppress("TooManyFunctions")
class ScriptingSystem(
    private val logger: LoggerService? = null,
    private val eventSystem: EventSystem? = null,
    services: ScriptServices = ScriptServices(),
    private val sceneManager: SceneManager? = null,
    projectRoot: () -> File? = { null },
    compileExecutor: Executor = compileThread,
    /**
     * Bytes of a script path or a pack path: `AssetPaths.readBytes` in the engine, so an exported game reads its
     * scripts and their precompiled classes from the pack; plain files by default.
     */
    private val readBytes: (String) -> ByteArray? = { path -> File(path).takeIf { it.isFile }?.readBytes() },
    /** The game module Kotlin scripts compile against; set through [gameModule]. */
    private val gameModuleSlot: AtomicReference<ScriptModule?> = AtomicReference(null),
    /** The hosts to run scripts with; null builds the platform's own, which [destroy] closes. The caller closes its own. */
    hosts: ScriptHostRegistry? = null,
) : System(), FixedStepListener {
    override val runsInEditMode: Boolean get() = true

    private val ownsHosts = hosts == null
    private val hosts: ScriptHostRegistry = hosts ?: ScriptHostRegistry().apply {
        val compiler = LazyScriptHost(ScriptLanguage.KOTLIN) { KotlinScriptHost(cacheDir = { projectRoot()?.let { File(it, SCRIPT_CACHE_DIR) } }, module = gameModuleSlot::get) }
        register(PrecompiledKotlinScriptHost(readBytes, fallback = compiler))
        register(LuaScriptHost())
        registerDiscovered(onError = { logger?.logError("Script host unavailable", it) })
    }

    private val sourceScripts = query(ScriptComponent::class)
    private val sceneScripts get() = sourceScripts.entities.mapNotNull { it.getComponent<ScriptComponent>() }
    private var wasRunning = false
    private val replayHold = ReplayHold()
    private var pendingScene: Scene? = null
    private var pendingFresh = false
    private var pendingLoad: String? = null
    private val sceneAnswer = SceneAnswer()

    /**
     * The scenes `ctx.scene.load` can open when they are not open yet: the exported game's pack (set by
     * `ProjectRuntime`), which opens only its start scene. Null in the editor, where the project's scenes are open.
     */
    var sceneSource: SceneSource? = null
    private var pendingRestart: (() -> Unit)? = null
    private var pendingQuit: (() -> Unit)? = null

    /** As the given controls, but a quit asked by several scripts (or every frame) quits once. */
    private val gameControls = services.game.let { game ->
        ScriptGameControls(
            game.player, game.language, game.setLanguage,
            quit = game.quit?.let { quit -> { pendingQuit = quit } },
            pause = game.pause,
        )
    }

    /** A loaded save (script or pause menu) tells the scripts, which read their values back from `ctx.saves.data`. */
    private val saveLoaded: () -> Unit = { if (scene.isRunning) runtime.postScriptEvent(ScriptSaveEvents.LOADED) }
    private val saveData = services.saveData

    /** Switches through [sceneManager] when there is one, else through the given services' switcher. */
    private val switcher = object : ScriptSceneSwitcher {
        override val currentName: String
            get() = if (sceneManager != null) sceneManager.currentScene?.name.orEmpty() else services.scenes.currentName

        override fun request(name: String): Boolean = request(name, fresh = false)

        /**
         * [fresh] enters the scene as it was before the game touched it, even when it is open: loaded again from
         * [sceneSource] when it is there, else put back by [SceneManager.restoreForPlay].
         */
        override fun request(name: String, fresh: Boolean): Boolean {
            if (sceneManager == null) return services.scenes.request(name, fresh)
            val isInSource = sceneSource?.has(name) == true
            val target = sceneManager.openScenes.firstOrNull { it.name == name }.takeUnless { fresh && isInSource }
            val exists = target != null || isInSource
            if (exists) {
                pendingScene = target
                pendingFresh = fresh
                pendingLoad = name.takeIf { target == null }
                sceneAnswer.give(opened = false)
            }
            return exists
        }

        override fun restart(): Boolean {
            pendingRestart = services.restart ?: return false
            return true
        }
    }

    /** `ctx.leaderboards`' engine client; [onlinePump] runs its answers. */
    private val leaderboards = services.leaderboards

    /**
     * Headless runs (`scene.run`, `skate test`): before the scripts update, wait (at most [onlineWaitMillis]) until
     * the engine has answered every `ctx.leaderboards` call of the scripts, so each answer reaches its script the
     * frame after the call however fast the frames run. Off in Play and the game, where the answer comes when it comes.
     */
    var waitForOnline: Boolean = false

    /** How long [waitForOnline] waits for the answers of one frame before giving up on them. */
    var onlineWaitMillis: Long = OnlineAnswers.WAIT_MS

    private val runtime = ScriptRuntime(
        hosts = this.hosts,
        services = ScriptServices(
            services.input, services.physics, switcher, services.random,
            services.inputContexts, services.saves, services.teleport, services.projectContext,
            navigation = services.navigation,
            noise = { noise -> eventSystem?.publish(noise) },
            restart = services.restart,
            game = gameControls,
            saveData = services.saveData,
            spawner = services.spawner,
            leaderboards = services.leaderboards,
            net = services.net,
            achievements = services.achievements,
            quests = services.quests,
            currency = services.currency,
            shops = services.shops,
            items = services.items,
            weapons = services.weapons,
            skills = services.skills,
            controls = services.controls,
            replay = services.replay,
            publish = services.publish,
        ),
        sceneRoot = { scene },
        onError = { eventSystem?.publish(ScriptErrorEvent(it)) },
        onReload = { path, remaining -> eventSystem?.publish(ScriptReloadEvent(path, remaining)) },
        logSink = { level, message -> logger?.log(message, level, source = "game") },
        fixedDeltaTime = { fixedTimeStep },
        compileExecutor = compileExecutor,
        readSource = { path -> readBytes(path)?.toString(Charsets.UTF_8) },
    )

    private val onlinePump = OnlineAnswers(runtime.pendingOnline, leaderboards) { message, error ->
        if (error == null) {
            logger?.log(message, LoggerService.LogLevel.WARN, source = "engine")
        } else {
            logger?.logError(message, error)
        }
    }

    /**
     * The project's game module (`ProjectModuleHost.scriptModule`), set after every module load. A change recompiles
     * the Kotlin scripts, so none keeps classes of the old module.
     */
    var gameModule: ScriptModule?
        get() = gameModuleSlot.get()
        set(value) {
            val old = gameModuleSlot.getAndSet(value)
            if (old?.key == value?.key && old?.classLoader === value?.classLoader) return
            runtime.recompile { path -> hosts.hostFor(path)?.language == ScriptLanguage.KOTLIN }
        }

    /** The run's online session ([ScriptServices.net]): its events reach the scripts, replicated fields go out. */
    private val netEvents = NetScriptEvents(services.net, { scene.isRunning }) { name, data ->
        runtime.postScriptEvent(name, data)
    }
    private val fieldSync = NetFieldSync(services.net, { scene }) {
        logger?.log(it, LoggerService.LogLevel.WARN, source = "engine")
    }

    /**
     * Loads a scene by name as `ctx.scene.load(name, fresh = true)` does (after this frame), even the current scene.
     * False when there is no such scene; otherwise [opened] gets true once the scene is the current one, or false when
     * it could not be opened or another request replaced this one. The online session uses it.
     */
    val requestScene: (name: String, opened: (Boolean) -> Unit) -> Boolean = { name, opened ->
        switcher.request(name, fresh = true).also { accepted ->
            if (accepted) sceneAnswer.expect(opened)
            if (accepted && sceneManager == null) sceneAnswer.give(opened = true)
        }
    }

    /** True while Play waits for scripts to compile; the editor shows "Compiling scripts…". */
    val isCompiling: Boolean get() = runtime.isCompiling

    private val onSceneOpened: (SceneAction.Opened) -> Unit = { precompile(it.scene) }

    private val onSceneSaved: (SceneAction.Saved) -> Unit = { saved ->
        if (sceneManager == null || saved.scene in sceneManager.openScenes) precompile(saved.scene)
    }

    init {
        eventSystem?.subscribe(SceneAction.Opened::class, onSceneOpened)
        eventSystem?.subscribe(SceneAction.Saved::class, onSceneSaved)
        (GameplayEventBindings.types + PhysicsEventBindings.types + SkillEventBindings.types).forEach { type ->
            eventSystem?.subscribe(type) { if (scene.isRunning) runtime.post(it) }
        }
        eventSystem?.subscribe<AnimationEvent> { if (scene.isRunning) runtime.post(it) }
        eventSystem?.subscribe<AchievementUnlocked> {
            if (scene.isRunning) runtime.postScriptEvent(ScriptAchievementEvents.UNLOCKED, it.definition.id)
        }
        eventSystem?.subscribe<QuestCompleted> {
            if (scene.isRunning) runtime.postScriptEvent(ScriptQuestEvents.COMPLETED, it.quest.id)
        }
        eventSystem?.subscribe<StatChanged> {
            val owner = it.owner as? GameObject
            if (scene.isRunning && owner != null) {
                runtime.postScriptEvent(ScriptStatEvents.CHANGED, ScriptStatChange(owner.uId, it.stat, it.old, it.new))
            }
        }
        eventSystem?.subscribe<UiButtonClicked> { uiClicked(it.button) }
        eventSystem?.subscribe<UiFocusChanged> { uiFocusChanged(it.previous, it.focused) }
        eventSystem?.subscribe<UiHoverChanged> { if (scene.isRunning) runtime.postUiHover(it.previous, it.hovered) }
        eventSystem?.subscribe<UiTextSubmitted> { if (scene.isRunning) runtime.postUiTextSubmit(it.input, it.text) }
        eventSystem?.subscribe<UiSliderChanged> {
            if (scene.isRunning) runtime.postUiSliderChange(it.slider, it.value)
        }
        saveData.onLoaded(saveLoaded)
    }

    /** Sends `ui.clicked` for [button] to the scripts' handlers before their next update; ignored outside Play. */
    fun uiClicked(button: GameObject) {
        if (scene.isRunning) runtime.postUiClick(button)
    }

    /** Sends `ui.focus_changed` ([from] lost focus, [to] has it; null for none) before the scripts' next update; ignored outside Play. */
    fun uiFocusChanged(from: GameObject?, to: GameObject?) {
        if (scene.isRunning) runtime.postUiFocus(from, to)
    }

    override fun init(scene: Scene) {
        runtime.stop()
        wasRunning = false
        replayHold.reset()
        super.init(scene)
        precompile(scene)
    }

    fun precompile(scene: Scene) = runtime.precompile(scriptPaths(scene))

    /**
     * Replaces the host of [host]'s extensions and closes the hosts it displaces. A platform registers its own before
     * the first scene opens (Android: precompiled Kotlin from dex, no compiler), since loaded scripts keep their host.
     */
    fun registerHost(host: ScriptHost) = hosts.register(host).forEach { it.close() }

    fun hostFor(path: String): ScriptHost? = hosts.hostFor(path)

    /**
     * While the game is paused (`ctx.game.paused`, the pause menu) scripts get their events but no updates, so a
     * script's own pause screen can resume on `game.pause_requested` or a button click. The same holds while the scene
     * shows a replay ([Scene.replay]), which a script can open and export (`ctx.replay`).
     */
    override val runsWhilePaused: Boolean get() = true

    /** `onFixedUpdate` runs before each physics step, so what a script sets on a body counts in that step. */
    override fun beforeFixedStep(fixedDt: Float) {
        if (!scene.isRunning || scene.isPaused || replayHold.isHolding(scene)) return
        runtime.fixedUpdate(sceneScripts, fixedDt)
    }

    override fun update(dt: Float) {
        if (scene.isPaused || (scene.isRunning && replayHold.holds(scene))) {
            if (scene.isRunning) {
                runtime.sendEvents()
                applyRequests()
            }
            return
        }
        if (scene.isRunning) {
            onlinePump.run(waitForOnline, onlineWaitMillis)
            netEvents.listen()
            fieldSync.step()
            runtime.update(sceneScripts, dt)
            wasRunning = true
            applyRequests()
        } else if (wasRunning) {
            runtime.stop()
            wasRunning = false
        }
    }

    /**
     * Compiles the scene's scripts without running them; true once each has compiled or failed to. The loading screen
     * ([com.pafoid.skate.engine.ui.SpawnLoadingSystem]) holds the game until then: nothing plays without its scripts.
     */
    fun loadScripts(): Boolean = runtime.load(sceneScripts)

    private fun applyRequests() {
        pendingScene?.let { target ->
            pendingScene = null
            enter(target, pendingFresh)
            sceneAnswer.give(opened = true)
        }
        pendingLoad?.let { name ->
            pendingLoad = null
            sceneAnswer.give(openFromSource(name))
        }
        pendingRestart?.let { restart ->
            pendingRestart = null
            restart()
        }
        pendingQuit?.let { quit ->
            pendingQuit = null
            quit()
        }
    }

    /** A current scene that is put back has been loaded again by that: switching to it would load it twice. */
    private fun enter(target: Scene, fresh: Boolean) {
        val manager = sceneManager ?: return
        val restored = if (fresh) manager.restoreForPlay?.invoke(target) else null
        if (restored == null || restored !== manager.currentScene) manager.switchScene(restored ?: target)
    }

    /** The loaded scene replaces the open ones: a level loaded again starts fresh, and old ones free their memory. */
    private fun openFromSource(name: String): Boolean {
        val result = runCatching { sceneSource?.load(name) }
            .onFailure { logger?.logError("Could not load scene '$name'", it) }
        val loaded = result.getOrNull()
        if (loaded == null) {
            if (result.isSuccess) {
                logger?.log("Could not load scene '$name'", LoggerService.LogLevel.ERROR, source = "engine")
            }
            return false
        }
        sceneManager?.openScene(loaded, forceSingle = true)
        return true
    }

    override fun destroy() {
        eventSystem?.unsubscribe(SceneAction.Opened::class, onSceneOpened)
        eventSystem?.unsubscribe(SceneAction.Saved::class, onSceneSaved)
        runtime.stop()
        saveData.removeOnLoaded(saveLoaded)
        if (ownsHosts) hosts.closeAll()
        super.destroy()
    }
}

private class SceneAnswer {
    private var waiting: ((Boolean) -> Unit)? = null

    fun expect(opened: (Boolean) -> Unit) {
        waiting = opened
    }

    fun give(opened: Boolean) {
        val answer = waiting
        waiting = null
        answer?.invoke(opened)
    }
}

/** Scenes by name that are not open: the exported game's pack. */
interface SceneSource {
    fun has(name: String): Boolean

    /** A fresh scene, decoded and with its assets resolved; null when it cannot be read. */
    fun load(name: String): Scene?
}

const val SCRIPT_CACHE_DIR = ".skate/cache/scripts"

/** One thread: the Kotlin compiler is not thread-safe, and a cold compile blocks for seconds. */
internal val compileThread: Executor by lazy {
    Executors.newSingleThreadExecutor { r -> Thread(r, "skate-script-compiler").apply { isDaemon = true } }
}

fun scriptPaths(root: GameObject): List<String> {
    val out = ArrayList<String>()
    fun walk(node: GameObject) {
        node.getComponent<ScriptComponent>()?.path?.takeIf { it.isNotBlank() }?.let(out::add)
        node.children.forEach(::walk)
    }
    walk(root)
    return out.distinct()
}

private class ReplayHold {
    private var replaying = false

    fun isHolding(scene: Scene): Boolean = replaying || scene.replay != null

    fun holds(scene: Scene): Boolean {
        val endedLastFrame = replaying
        replaying = scene.replay != null
        return replaying || endedLastFrame
    }

    fun reset() {
        replaying = false
    }
}
