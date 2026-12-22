package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.core.Engine
import java.util.ServiceLoader

/**
 * A gameplay feature built into the engine whose classes live outside the `engine` package (skate, until it moves
 * into `engine/gameplay/skate`). Each is a `java.util.ServiceLoader` service of the engine runtime: every
 * project gets it, and it idles unless a scene has the components it acts on.
 */
interface BuiltInFeature {
    /** Process-wide and idempotent: component types, action presets, item sets, prediction models. */
    fun register()

    /** Idempotent per engine: systems and game options. Runs after the engine's own systems are added. */
    fun install(engine: Engine)
}

/**
 * The [BuiltInFeature]s. The registries they fill ([com.pafoid.skate.engine.ecs.components.ComponentRegistry],
 * [ActionPresets], [com.pafoid.skate.engine.gameplay.items.ItemSets], [com.pafoid.skate.engine.net.PredictionModels])
 * call [register] before they are read, and [Engine] calls it when it is built, so no entry point has to.
 */
object BuiltInFeatures {
    val all: List<BuiltInFeature> by lazy {
        ServiceLoader.load(BuiltInFeature::class.java, BuiltInFeature::class.java.classLoader).toList()
    }

    @Volatile
    private var registered = false

    /** True on the thread running the features' [BuiltInFeature.register]: they read the registries they fill. */
    private var registering = false

    fun register() {
        if (registered) return
        synchronized(this) {
            if (registered || registering) return
            registering = true
            try {
                all.forEach { it.register() }
            } finally {
                registering = false
            }
            registered = true
        }
    }

    fun install(engine: Engine) {
        register()
        all.forEach { it.install(engine) }
    }
}
