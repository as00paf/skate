package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.input.ActionMap

/**
 * Action sets that game code contributes to the engine's [ActionMap] without the engine importing the game (INP-10).
 * A game registers its preset at startup (e.g. alongside its character behaviors); the engine applies every preset
 * when it starts, when a scene loads and after [invalidate], so both the editor and the exported game get them. A
 * preset must only define what is missing or changed, so applying it again changes nothing and keeps the player's
 * bindings (profile overrides are kept by action id).
 */
object ActionPresets {
    private val presets = LinkedHashMap<String, (ActionMap) -> Unit>()

    /** Incremented when a preset registers or asks to be applied again; the engine re-applies on the next frame. */
    @Volatile
    var revision: Int = 0
        private set

    /** Adds or replaces the preset [id] (registering twice is harmless). */
    fun register(id: String, preset: (ActionMap) -> Unit) {
        presets[id] = preset
        revision++
    }

    /** A preset's actions changed (e.g. the player picked another control scheme): apply again on the next frame. */
    fun invalidate() {
        revision++
    }

    /** Removes the preset [id]. Actions it already defined stay in the maps it was applied to. */
    fun unregister(id: String) {
        if (presets.remove(id) != null) revision++
    }

    val ids: Set<String> get() = presets.keys

    @Volatile
    private var cachedActions: Pair<Int, Map<String, Set<String>>>? = null

    /**
     * The action ids each preset defines, by preset id in registration order (INP-18: the editor lists, filters and
     * resets a preset's actions). Each preset is applied to an empty [ActionMap], so nothing live changes; cached
     * until the next [revision].
     */
    fun actions(): Map<String, Set<String>> {
        val rev = revision
        cachedActions?.takeIf { it.first == rev }?.let { return it.second }
        val result: Map<String, Set<String>> = presets.mapValues { (_, preset) ->
            ActionMap().also(preset).definitions().mapTo(LinkedHashSet<String>()) { it.id }
        }
        cachedActions = rev to result
        return result
    }

    fun applyTo(map: ActionMap): ActionMap {
        presets.values.forEach { it(map) }
        return map
    }
}
