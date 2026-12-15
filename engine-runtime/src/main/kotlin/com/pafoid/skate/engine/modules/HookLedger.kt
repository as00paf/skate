package com.pafoid.skate.engine.modules

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.GameComponents
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.gameplay.items.ItemSets
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.net.PredictionModel
import com.pafoid.skate.engine.net.PredictionModels
import com.pafoid.skate.engine.ui.GameOption
import com.pafoid.skate.engine.ui.GameOptions
import kotlinx.serialization.KSerializer
import kotlin.reflect.KClass

/**
 * Records every registration a module or project script makes under an owner (the module, or the script's path), so
 * [release] can undo them all in reverse order. Hooks are only valid inside [record] (or [register] / [install]); a
 * block that throws rolls back what it registered, and the failure is returned, never thrown.
 *
 * An id or type already held by the engine or by another owner is refused with a [HookConflictException] naming both
 * owners; nothing is silently replaced.
 *
 * @param onHandlerError receives an exception thrown by an event handler registered through [on]
 */
class HookLedger(
    private val onHandlerError: (owner: String, error: Throwable) -> Unit = { _, _ -> },
) : GameHooks, EngineHooks {

    companion object {
        /**
         * The process's ledger: the project's module and its project scripts register here, so a registration from one
         * is refused when the other holds it. Handler errors go to the engine log.
         */
        val process: HookLedger by lazy {
            HookLedger { owner, e -> LoggerService().logError("Event handler of '$owner' failed", e) }
        }
    }

    /** The per-engine registries [EngineHooks] write to. */
    class EngineTargets(val systems: SystemManager, val events: EventSystem, val options: GameOptions) {
        companion object {
            fun of(engine: Engine) = EngineTargets(engine.systemManager, engine.eventSystem, engine.gameOptions)
        }
    }

    private class Entry(val owner: String, val kind: String, val key: String, val scope: Any?, val undo: () -> Unit)

    private val entries = mutableListOf<Entry>()
    private var currentOwner: String? = null
    private var currentTargets: EngineTargets? = null

    /** Owners with at least one live registration, in first-registration order. */
    val owners: Set<String> @Synchronized get() = entries.mapTo(LinkedHashSet()) { it.owner }

    /** What [owner] holds, as `kind:key`, in registration order. */
    @Synchronized
    fun entries(owner: String): List<String> = entries.filter { it.owner == owner }.map { "${it.kind}:${it.key}" }

    fun register(owner: String, module: GameModule): Result<Unit> = record(owner) { module.register(it) }

    fun install(owner: String, module: GameModule, engine: Engine): Result<Unit> =
        record(owner, EngineTargets.of(engine)) { module.install(engine, it) }

    /**
     * Runs [block] with this ledger as [owner]'s hooks; [EngineHooks] need [targets]. If [block] throws, the
     * registrations it made are undone and the error is returned; registrations from earlier calls stay.
     */
    @Synchronized
    fun record(owner: String, targets: EngineTargets? = null, block: (HookLedger) -> Unit): Result<Unit> {
        check(currentOwner == null) { "'$owner' cannot register while '$currentOwner' is registering" }
        currentOwner = owner
        currentTargets = targets
        val mark = entries.size
        return try {
            block(this)
            Result.success(Unit)
        } catch (e: Throwable) {
            undo(entries.subList(mark, entries.size))
            Result.failure(e)
        } finally {
            currentOwner = null
            currentTargets = null
        }
    }

    /** Undoes everything [owner] registered, newest first; returns how many registrations were released. */
    @Synchronized
    fun release(owner: String): Int {
        val owned = entries.filter { it.owner == owner }
        entries.removeAll { it.owner == owner }
        owned.asReversed().forEach { runCatching(it.undo) }
        return owned.size
    }

    /** Undoes [range] newest first and removes it from [entries]. */
    private fun undo(range: MutableList<Entry>) {
        val undone = range.toList()
        range.clear()
        undone.asReversed().forEach { runCatching(it.undo) }
    }

    private fun owner(): String = currentOwner ?: error("hooks are only valid inside HookLedger.record")

    private fun targets(): EngineTargets =
        currentTargets ?: error("engine hooks are only valid in GameModule.install, '${owner()}' called one in register")

    /** Throws if [key] is held; otherwise records [undo] for it. */
    private inline fun claim(kind: String, key: String, scope: Any?, heldByRegistry: Boolean, noinline undo: () -> Unit, apply: () -> Unit) {
        val owner = owner()
        val holder = entries.firstOrNull { it.kind == kind && it.key == key && it.scope === scope }?.owner
            ?: HookConflictException.ENGINE.takeIf { heldByRegistry }
        if (holder != null) throw HookConflictException(kind, key, owner, holder)
        apply()
        entries += Entry(owner, kind, key, scope, undo)
    }

    /**
     * A registration of [kind] under [key] that these hooks do not know (script data components, script systems):
     * refused like the others when another owner holds it, or when [heldByRegistry]; otherwise [apply] runs and
     * [release] runs [undo]. [scope] separates registries (one per engine); null for process-wide ones.
     */
    @Synchronized
    internal fun claimExternal(kind: String, key: String, scope: Any?, heldByRegistry: Boolean, apply: () -> Unit, undo: () -> Unit) =
        claim(kind, key, scope, heldByRegistry, undo, apply)

    /** [system] under [key] instead of its class (several script systems share one class). Needs [EngineTargets]. */
    @Synchronized
    internal fun system(system: System, key: String) {
        val systems = targets().systems
        claim("system", key, systems, false, { systems.removeSystem(system); system.destroy() }) { systems.addSystem(system) }
    }

    /** Records a registration made outside these hooks, so [release] and rollbacks undo it with the others. */
    @Synchronized
    internal fun track(kind: String, key: String, undo: () -> Unit) {
        entries += Entry(owner(), kind, key, null, undo)
    }

    @Synchronized
    override fun <T : Component> component(type: KClass<T>, serializer: KSerializer<T>, create: () -> T) =
        claim("component", type.java.name, null, GameComponents.isRegistered(type), { GameComponents.unregister(type) }) {
            GameComponents.register(type, serializer, create)
        }

    @Synchronized
    override fun actionPreset(id: String, preset: (ActionMap) -> Unit) =
        claim("action preset", id, null, id in ActionPresets.ids, { ActionPresets.unregister(id) }) {
            ActionPresets.register(id, preset)
        }

    @Synchronized
    override fun itemSet(id: String, paths: List<String>) =
        claim("item set", id, null, id in ItemSets.ids, { ItemSets.unregister(id) }) {
            ItemSets.register(id, paths.toList())
        }

    @Synchronized
    override fun predictionModel(id: String, model: PredictionModel) =
        claim("prediction model", id, null, PredictionModels[id] != null, { PredictionModels.unregister(id) }) {
            PredictionModels.register(id, model)
        }

    @Synchronized
    override fun system(system: System) {
        val systems = targets().systems
        val type = system::class
        claim("system", type.java.name, systems, systems.systems.any { it::class == type }, { systems.removeSystem(system); system.destroy() }) {
            systems.addSystem(system)
        }
    }

    @Synchronized
    override fun option(option: GameOption) {
        val options = targets().options
        claim("option", option.id, options, option.id in options, { options.unregister(option.id) }) {
            options.register(option)
        }
    }

    @Synchronized
    override fun <E : Event> on(type: KClass<E>, handler: (E) -> Unit) {
        val events = targets().events
        val owner = owner()
        val guarded: (E) -> Unit = { event ->
            try {
                handler(event)
            } catch (e: Throwable) {
                onHandlerError(owner, e)
            }
        }
        events.subscribe(type, guarded)
        entries += Entry(owner, "event", type.java.name, events) { events.unsubscribe(type, guarded) }
    }
}
