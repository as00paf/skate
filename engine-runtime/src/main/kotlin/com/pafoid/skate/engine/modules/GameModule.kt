package com.pafoid.skate.engine.modules

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.net.PredictionModel
import com.pafoid.skate.engine.ui.GameOption
import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer
import kotlin.reflect.KClass

/**
 * A project's game code (its `Code/` folder). Everything it registers goes through a [HookLedger], which releases it
 * when the module unloads or reloads, so a module never writes cleanup.
 */
interface GameModule {
    /** Called once, before any scene loads: component types, action presets, item sets, prediction models. */
    fun register(hooks: GameHooks) {}

    /** Called per engine (editor Play, exported game): systems, pause menu options, event handlers. */
    fun install(engine: Engine, hooks: EngineHooks) {}
}

/** Process-wide registrations. Each one refuses an id or type that the engine or another owner already holds. */
interface GameHooks {
    fun <T : Component> component(type: KClass<T>, serializer: KSerializer<T>, create: () -> T)
    fun actionPreset(id: String, preset: (ActionMap) -> Unit)
    fun itemSet(id: String, paths: List<String>)
    fun predictionModel(id: String, model: PredictionModel)
}

inline fun <reified T : Component> GameHooks.component(noinline create: () -> T) =
    component(T::class, serializer<T>(), create)

/** Registrations on one engine. */
interface EngineHooks {
    /** Ordered by its phase, `runsAfter` and `runsBefore`. A system type the engine already runs is refused. */
    fun system(system: System)
    fun option(option: GameOption)
    fun <E : Event> on(type: KClass<E>, handler: (E) -> Unit)
}

inline fun <reified E : Event> EngineHooks.on(noinline handler: (E) -> Unit) = on(E::class, handler)

/** A registration refused because [holder] (another owner, or [ENGINE]) already holds [key]. */
class HookConflictException(val kind: String, val key: String, val owner: String, val holder: String) :
    IllegalStateException("$kind '$key' from '$owner' is already registered by ${if (holder == ENGINE) "the engine" else "'$holder'"}") {
    companion object {
        /** The holder of a registration made outside any ledger (built-in features, the engine itself). */
        const val ENGINE = "<engine>"
    }
}
