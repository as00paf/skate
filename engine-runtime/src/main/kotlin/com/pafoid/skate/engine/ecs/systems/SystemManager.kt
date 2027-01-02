package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.random.RandomService
import com.pafoid.skate.engine.ecs.replay.ReplayPlayback
import java.util.Collections
import java.util.IdentityHashMap

const val DEFAULT_FIXED_TIME_STEP = 1f / 60f

class SystemManager {
    private val _systems = mutableListOf<System>()
    private val pendingSystems = mutableListOf<System>()
    private var systemsNeedSort = true
    private var accumulator = 0f

    var fixedTimeStep = DEFAULT_FIXED_TIME_STEP
        set(value) {
            field = value
            (_systems + pendingSystems).forEach { it.fixedTimeStep = value }
        }
    var maxFixedSteps = 5
    private var loadedScene: Scene? = null
    private var hasStarted = false

    val systems: List<System> get() = _systems

    val random = RandomService()
    private var sceneWasRunning = false

    /**
     * Runtime pause (pause menu): only [System.runsWhilePaused] systems update, fixed steps do not run and time does
     * not accumulate, so the scene resumes exactly where it stopped. Render systems always run. The loaded scene's
     * [Scene.isPaused] mirrors it immediately; [loadScene] (scene switch, Restart) clears it.
     * See docs/design/pause-semantics.md.
     */
    var paused = false
        set(value) {
            field = value
            loadedScene?.isPaused = value
        }

    fun start() {
        sortSystemsIfNeeded()
        systems.forEach { call(it, SystemStage.START) { it.start() } }
        hasStarted = true
    }

    fun loadScene(scene: Scene) {
        sortSystemsIfNeeded()
        leaveReplay()
        loadedScene?.isPaused = false
        loadedScene = scene
        paused = false
        accumulator = 0f
        systems.forEach {
            call(it, SystemStage.INIT) { it.init(scene) }
        }
    }

    fun update(dt: Float) {
        sortSystemsIfNeeded()
        val running = loadedScene?.isRunning == true
        if (running && !sceneWasRunning) {
            random.restart()
            accumulator = 0f
        }
        sceneWasRunning = running
        syncReplay()
        updating = true
        try {
            notifyFrame { it.beginFrame() }
            runPhase(SystemPhase.PRE_UPDATE, SystemStage.UPDATE) { it.update(dt) }

            if (!simulationFrozen) accumulator += dt
            var steps = 0
            while (!simulationFrozen && accumulator >= fixedTimeStep && steps < maxFixedSteps) {
                notifyFixedStep()
                runPhase(SystemPhase.FIXED_UPDATE, SystemStage.FIXED_UPDATE) { it.fixedUpdate(fixedTimeStep) }
                accumulator -= fixedTimeStep
                steps++
            }
            if (steps == maxFixedSteps) accumulator = accumulator.coerceAtMost(fixedTimeStep)

            updateFixedStepAlpha()
            runPhase(SystemPhase.UPDATE, SystemStage.UPDATE) { it.update(dt) }
            runPhase(SystemPhase.LATE_UPDATE, SystemStage.UPDATE) { it.update(dt) }
            notifyFrame { it.endFrame() }
        } finally {
            updating = false
        }

        processPendingRemovals()
        processPendingSystems()
    }

    private fun updateFixedStepAlpha() {
        val alpha = if (fixedTimeStep > 0f) (accumulator / fixedTimeStep).coerceIn(0f, 1f) else 0f
        _systems.forEach { it.fixedStepAlpha = alpha }
    }

    fun render() {
        sortSystemsIfNeeded()
        val alpha = if (fixedTimeStep > 0f) (accumulator / fixedTimeStep).coerceIn(0f, 1f) else 0f
        runPhase(SystemPhase.RENDER, SystemStage.RENDER) { it.render(alpha) }
    }

    /** Systems in execution order (phase, then dependency order, then registration order). */
    val executionOrder: List<System> get() {
        sortSystemsIfNeeded()
        return _systems.toList()
    }

    private var updating = false
    private val pendingRemovals = mutableListOf<System>()

    /** Edit mode: a scene is loaded and not in Play; only [System.runsInEditMode] systems run then. */
    val isEditMode: Boolean get() = loadedScene?.let { !it.isRunning } ?: false

    /**
     * Replay mode: the loaded scene has a [Scene.replay]; only [System.runsInReplay] systems run, whether paused or
     * not, and no fixed step runs. Entering saves the live state the replay tracks change; clearing [Scene.replay] or
     * loading another scene restores it at the next [update].
     */
    val isReplayMode: Boolean get() = activeReplay != null

    private val simulationFrozen: Boolean get() = paused || isReplayMode

    private var activeReplay: ReplayPlayback? = null
    private var replayScene: Scene? = null

    private fun syncReplay() {
        val scene = loadedScene ?: return leaveReplay()
        val wanted = scene.replay
        if (wanted === activeReplay) return
        leaveReplay()
        if (wanted != null) {
            activeReplay = wanted
            replayScene = scene
            wanted.enter(scene)
        }
    }

    private fun leaveReplay() {
        val playback = activeReplay ?: return
        val scene = replayScene
        activeReplay = null
        replayScene = null
        if (scene != null) {
            playback.exit(scene)
            if (scene.replay === playback) scene.replay = null
        }
    }

    private inline fun runPhase(phase: SystemPhase, stage: SystemStage, action: (System) -> Unit) {
        val editMode = isEditMode
        val replay = isReplayMode
        for (system in _systems.toTypedArray()) {
            if (!system.enabled || system.phase != phase || system in pendingRemovals) continue
            if (editMode && !system.runsInEditMode) continue
            if (isFrozen(system, phase, replay)) continue
            call(system, stage) { action(system) }
        }
    }

    private inline fun notifyFrame(action: (FrameListener) -> Unit) {
        if (isReplayMode) return
        for (system in _systems.toTypedArray()) {
            if (system !is FrameListener || !system.enabled || system in pendingRemovals) continue
            call(system, SystemStage.UPDATE) { action(system) }
        }
    }

    private fun notifyFixedStep() {
        for (system in _systems.toTypedArray()) {
            if (system !is FixedStepListener || !system.enabled || system in pendingRemovals) continue
            call(system, SystemStage.FIXED_UPDATE) { system.beforeFixedStep(fixedTimeStep) }
        }
    }

    private fun isFrozen(system: System, phase: SystemPhase, replay: Boolean): Boolean = when {
        replay -> !system.runsInReplay
        else -> paused && phase != SystemPhase.RENDER && !system.runsWhilePaused
    }

    private val errorHandlers = IdentityHashMap<System, SystemErrorHandler>()
    private val failedSystems: MutableSet<System> = Collections.newSetFromMap(IdentityHashMap())

    /** True once the [SystemErrorHandler] of [system] disabled it; cleared when the system is removed. */
    fun isFailed(system: System): Boolean = system in failedSystems

    /**
     * Runs one lifecycle call of [system]. Without a handler the exception propagates; with one it goes to the
     * handler, and a failed system gets no call but [SystemStage.DESTROY]. JVM errors (out of memory) always propagate.
     */
    private inline fun call(system: System, stage: SystemStage, block: () -> Unit) {
        val handler = errorHandlers[system] ?: return block()
        if (stage != SystemStage.DESTROY && system in failedSystems) return
        try {
            block()
        } catch (e: VirtualMachineError) {
            throw e
        } catch (e: Throwable) {
            if (handler.onError(system, stage, e) == SystemErrorAction.DISABLE) {
                failedSystems.add(system)
                system.enabled = false
            }
        }
    }

    private fun processPendingRemovals() {
        pendingRemovals.toList().forEach { removeSystem(it) }
        pendingRemovals.clear()
    }

    /**
     * Registers [system]. With [onError], every exception of its lifecycle calls goes to that handler instead of
     * the caller (see [SystemErrorHandler]); the system stays itself, so [getSystem] and ordering see its type.
     */
    fun addSystem(system: System, isRunning: Boolean = false, onError: SystemErrorHandler? = null) {
        system.randomService = random
        system.fixedTimeStep = fixedTimeStep
        if (onError != null) errorHandlers[system] = onError
        if (!isRunning) {
            _systems.add(system)
            systemsNeedSort = true
            loadedScene?.let { scene ->
                call(system, SystemStage.INIT) { system.init(scene) }
                if (hasStarted) {
                    call(system, SystemStage.START) { system.start() }
                }
            }
        } else {
            pendingSystems.add(system)
        }
    }

    fun removeSystem(system: System) {
        if (updating) {
            pendingRemovals.add(system)
            return
        }
        _systems.remove(system)
        pendingSystems.remove(system)
        errorHandlers.remove(system)
        failedSystems.remove(system)
        systemsNeedSort = true
    }

    inline fun <reified T : System> getSystem(): T? {
        return systems.filterIsInstance<T>().firstOrNull()
    }

    private fun sortSystemsIfNeeded() {
        if (systemsNeedSort) {
            val ordered = SystemOrdering.resolve(_systems)
            _systems.clear()
            _systems.addAll(ordered)
            systemsNeedSort = false
        }
    }

    private fun processPendingSystems() {
        val scene = loadedScene
        pendingSystems.forEach { system ->
            _systems.add(system)
            if (scene != null) {
                call(system, SystemStage.INIT) { system.init(scene) }
            }
            if (hasStarted) {
                call(system, SystemStage.START) { system.start() }
            }
            systemsNeedSort = true
        }

        pendingSystems.clear()
    }

    fun resetSystemCaches() {
        _systems.forEach { system ->
            call(system, SystemStage.INVALIDATE_CACHE) { system.invalidateCache() }
        }
        pendingSystems.forEach { system ->
            call(system, SystemStage.INVALIDATE_CACHE) { system.invalidateCache() }
        }
    }

    fun destroy() {
        leaveReplay()
        _systems.forEach { call(it, SystemStage.DESTROY) { it.destroy() } }
        _systems.clear()
        pendingSystems.clear()
        pendingRemovals.clear()
        errorHandlers.clear()
        failedSystems.clear()
        accumulator = 0f
        loadedScene = null
        hasStarted = false
        systemsNeedSort = false
    }
}
