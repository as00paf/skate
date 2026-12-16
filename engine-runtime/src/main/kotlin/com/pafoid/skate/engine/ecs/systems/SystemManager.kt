package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.random.RandomService
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.reflect.KClass

class SystemManager {
    private val _systems = mutableListOf<System>()
    private val pendingSystems = mutableListOf<System>()
    private var systemsNeedSort = true
    private var accumulator = 0f

    var fixedTimeStep = 1f / 60f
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
        // A pause never carries over to another scene.
        loadedScene?.isPaused = false
        loadedScene = scene
        paused = false
        systems.forEach {
            call(it, SystemStage.INIT) { it.init(scene) }
        }
    }

    fun update(dt: Float) {
        sortSystemsIfNeeded()
        // Every Play run replays the same random values: streams rewind when the scene starts running.
        val running = loadedScene?.isRunning == true
        if (running && !sceneWasRunning) random.restart()
        sceneWasRunning = running
        // Snapshot: systems may be added/removed (deferred) while updating
        updating = true
        try {
            runPhase(SystemPhase.PRE_UPDATE, SystemStage.UPDATE) { it.update(dt) }

            if (!paused) accumulator += dt
            var steps = 0
            while (!paused && accumulator >= fixedTimeStep && steps < maxFixedSteps) {
                runPhase(SystemPhase.FIXED_UPDATE, SystemStage.FIXED_UPDATE) { it.fixedUpdate(fixedTimeStep) }
                accumulator -= fixedTimeStep
                steps++
            }
            if (steps == maxFixedSteps) accumulator = accumulator.coerceAtMost(fixedTimeStep)

            updateFixedStepAlpha()
            runPhase(SystemPhase.UPDATE, SystemStage.UPDATE) { it.update(dt) }
            runPhase(SystemPhase.LATE_UPDATE, SystemStage.UPDATE) { it.update(dt) }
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

    private inline fun runPhase(phase: SystemPhase, stage: SystemStage, action: (System) -> Unit) {
        for (system in _systems.toTypedArray()) {
            if (!system.enabled || system.phase != phase || system in pendingRemovals) continue
            if (paused && phase != SystemPhase.RENDER && !system.runsWhilePaused) continue
            call(system, stage) { action(system) }
        }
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

    // Coarse priority, kept for compatibility: maps to a default phase.
    enum class ExecutionPriority(val phase: SystemPhase) {
        EARLY(SystemPhase.PRE_UPDATE),      // Input, timing systems
        DEFAULT(SystemPhase.UPDATE),        // Physics, animation systems
        LATE(SystemPhase.LATE_UPDATE)       // Camera, audio systems
    }
}
