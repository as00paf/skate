package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.input.ActionMap

/**
 * Action sets game code contributes to the engine's [ActionMap] without the engine importing the game. A preset only
 * defines what is missing, so applying it again changes nothing and keeps the player's bindings.
 */
object ActionPresets {
    private val presets = LinkedHashMap<String, (ActionMap) -> Unit>()

    @Volatile
    var revision: Int = 0
        private set

    fun register(id: String, preset: (ActionMap) -> Unit) {
        presets[id] = preset
        revision++
    }

    fun invalidate() {
        revision++
    }

    /** Actions it already defined stay in the maps it was applied to. */
    fun unregister(id: String) {
        if (presets.remove(id) != null) revision++
    }

    val ids: Set<String> get() = presets.keys.also { BuiltInFeatures.register() }

    @Volatile
    private var cachedActions: Pair<Int, Map<String, Set<String>>>? = null

    /** Each preset is applied to an empty [ActionMap], so nothing live changes; cached until the next [revision]. */
    fun actions(): Map<String, Set<String>> {
        BuiltInFeatures.register()
        val rev = revision
        cachedActions?.takeIf { it.first == rev }?.let { return it.second }
        val result: Map<String, Set<String>> = presets.mapValues { (_, preset) ->
            ActionMap().also(preset).definitions().mapTo(LinkedHashSet<String>()) { it.id }
        }
        cachedActions = rev to result
        return result
    }

    fun applyTo(map: ActionMap): ActionMap {
        BuiltInFeatures.register()
        presets.values.forEach { it(map) }
        return map
    }
}
