package com.pafoid.skate.engine.input

/** Where the player's bindings are kept between runs, by action id: the game's settings file. */
interface PlayerBindingStore {
    fun read(): Map<String, List<ActionBinding>>
    fun write(bindings: Map<String, List<ActionBinding>>)
}

/**
 * The bindings the player changed in the running game, over the project's ([BindingLayer.PLAYER] of [map]). They
 * apply only between [start] and [stop], so editing the project after a Play run shows the project's own bindings.
 * Every change is written to [store] at once; without a store it lasts until the project closes.
 */
class PlayerBindings(private val map: ActionMap, private val store: () -> PlayerBindingStore?) {
    private var kept: Map<String, List<ActionBinding>> = emptyMap()
    private var active = false

    /** The scene plays: the player's bindings apply. */
    fun start() {
        active = true
        map.loadPlayerBindings(store()?.read() ?: kept)
    }

    fun stop() {
        active = false
        map.loadPlayerBindings(emptyMap())
    }

    /** Another settings file is in use, or none. */
    fun storeChanged() {
        kept = emptyMap()
        if (active) start()
    }

    /**
     * Binds [source] to action [id] in place of its binding number [slot], or, when [slot] is null, of its first
     * binding on the same device; an action without one gets it as one more binding. The direction and strength the
     * replaced binding gave the action are kept ([ActionBinding.inPlaceOf]).
     */
    fun rebind(id: String, source: ActionBinding, slot: Int?, resolution: ConflictResolution): RebindResult {
        val current = map.bindings(id)
        val index = slot ?: current.indexOfFirst { it.scheme() == source.scheme() }.takeIf { it >= 0 }
        val replaced = index?.let(current::getOrNull)
        val binding = replaced?.let { source.inPlaceOf(it, map.isAnalog(id)) } ?: source
        return map.rebind(id, index, binding, resolution, BindingLayer.PLAYER)
            .also { if (it is RebindResult.Success) save() }
    }

    /** Gives action [id] one more binding, after its others. */
    fun add(id: String, binding: ActionBinding, resolution: ConflictResolution): RebindResult =
        map.rebind(id, null, binding, resolution, BindingLayer.PLAYER)
            .also { if (it is RebindResult.Success) save() }

    /** Takes binding number [slot] from action [id], which may be left with none; false when there is no such one. */
    fun remove(id: String, slot: Int): Boolean =
        map.removeBinding(id, slot, BindingLayer.PLAYER).also { if (it) save() }

    /** Back to the project's bindings; false for an unknown action. */
    fun reset(id: String): Boolean {
        if (map.definition(id) == null) return false
        map.loadPlayerBindings(map.playerBindings() - id)
        save()
        return true
    }

    fun resetAll() {
        map.loadPlayerBindings(emptyMap())
        save()
    }

    private fun save() {
        val bindings = map.playerBindings()
        kept = bindings
        store()?.write(bindings)
    }
}
