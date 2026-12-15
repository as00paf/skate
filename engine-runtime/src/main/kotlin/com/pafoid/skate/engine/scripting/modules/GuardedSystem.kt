package com.pafoid.skate.engine.scripting.modules

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import kotlin.reflect.KClass

/**
 * Runs a module [System] so that an exception never escapes into the frame: the first one disables this system
 * (until the next reload or Play, which build new instances) and goes to [onError] with the phase it came from.
 * Order, phase and pause behavior are the wrapped system's.
 *
 * Limitation: `SystemManager.getSystem<T>()` and `runsAfter`/`runsBefore` naming a module system type do not match the
 * wrapper; module systems that must order between themselves use phases.
 */
internal class GuardedSystem(
    val inner: System,
    private val onError: (system: System, phase: String, error: Throwable) -> Unit,
) : System(inner.priority) {
    override val phase: SystemPhase get() = inner.phase
    override val runsAfter: List<KClass<out System>> get() = inner.runsAfter
    override val runsBefore: List<KClass<out System>> get() = inner.runsBefore
    override val runsWhilePaused: Boolean get() = inner.runsWhilePaused
    override val displayName: String get() = inner.displayName
    override val randomStreamName: String get() = inner.randomStreamName

    /** True once an exception disabled it. */
    var failed = false
        private set

    private inline fun guard(what: String, block: () -> Unit) {
        if (failed) return
        try {
            block()
        } catch (e: Throwable) {
            failed = true
            enabled = false
            onError(inner, what, e)
        }
    }

    override fun init(scene: Scene) {
        super.init(scene)
        guard("init") { inner.init(scene) }
    }

    override fun start() = guard("start") { inner.start() }

    override fun update(dt: Float) = guard("update") {
        if (inner.enabled) {
            inner.fixedStepAlpha = fixedStepAlpha
            inner.update(dt)
        }
    }

    override fun fixedUpdate(fixedDt: Float) = guard("fixedUpdate") { if (inner.enabled) inner.fixedUpdate(fixedDt) }

    override fun render(alpha: Float) = guard("render") { if (inner.enabled) inner.render(alpha) }

    override fun invalidateCache() {
        super.invalidateCache()
        guard("invalidateCache") { inner.invalidateCache() }
    }

    /** Always reaches the wrapped system, even after a failure, so it can free what it holds. */
    override fun destroy() {
        super.destroy()
        try {
            inner.destroy()
        } catch (e: Throwable) {
            onError(inner, "destroy", e)
        }
    }
}
