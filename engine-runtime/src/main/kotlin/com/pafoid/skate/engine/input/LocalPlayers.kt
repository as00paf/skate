package com.pafoid.skate.engine.input

/**
 * Local players' input, one gamepad each (0-based: player 0 = first gamepad): the same actions, bindings, dead zones
 * and context stack as the single-player input, but each reader sees only its player's pad, never the keyboard or
 * mouse, and is neutral while the player has no pad. Readers are made on first use; [update] advances them all.
 */
class LocalPlayers(
    private val provider: InputProvider,
    private val actions: ActionMap,
    private val contexts: InputContextStack,
    /** What a player's reader sees of its devices ([BindingListener.gate]). */
    private val gate: (RawInput) -> RawInput = { it },
    private val deadZones: () -> DeadZoneSettings,
) {
    private val readers = arrayOfNulls<ActionInputReader>(MAX_LOCAL_PLAYERS)

    /** Player [index]'s input; throws for an index outside 0 until [MAX_LOCAL_PLAYERS]. */
    fun reader(index: Int): InputReader {
        require(index in readers.indices) { "Player $index is out of range (0 to ${MAX_LOCAL_PLAYERS - 1})" }
        return readerAt(index)
    }

    /** Player [index]'s input, or null for an index out of range. */
    fun readerOrNull(index: Int): ActionInputReader? {
        if (index !in readers.indices) return null
        return readerAt(index)
    }

    private fun readerAt(index: Int): ActionInputReader =
        readers[index] ?: ActionInputReader(
            gate(ProviderRawInput(provider, index)), actions,
            deadZones = deadZones, contexts = contexts, scripted = ScriptedActions(),
        ).also { readers[index] = it }

    /** Players whose pad is connected. */
    val connected: Int get() = readers.indices.count(::isConnected)

    /** A pad an input timeline presses counts as connected. */
    fun isConnected(index: Int): Boolean =
        provider.players.isConnected(index) || index in 0 until provider.scripted.pads

    /** Joystick id of player [index]'s pad (for rumble), or -1. */
    fun joystick(index: Int): Int = provider.players.joystick(index)

    /** Once per frame, after the devices are polled: advances each player's action edges. */
    fun update() = readers.forEach { it?.update() }

    /** Lets go of every action an input timeline holds for a player. */
    fun clearScripted() = readers.forEach { it?.scripted?.clear() }
}
