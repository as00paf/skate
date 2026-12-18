package com.pafoid.skate.engine.input

const val MAX_LOCAL_PLAYERS = 4

/** [player] got pad [jid] ([connected]) or lost it; [name] is the pad's name on connect. */
data class PlayerSlotEvent(val player: Int, val jid: Int, val connected: Boolean, val name: String?)

/**
 * Local players and their gamepads, one pad per player (the keyboard and mouse belong to no player). A pad that
 * connects takes the lowest slot without a pad; a pad that disconnects leaves its slot empty and no other slot moves,
 * so player 2 never ends up on player 1's entity. Pads beyond [maxPlayers] wait unassigned until [assign] seats them.
 */
class PlayerSlots(val maxPlayers: Int = MAX_LOCAL_PLAYERS) {
    private val jids = IntArray(maxPlayers) { NO_PAD }
    private val waiting = ArrayList<Int>()
    private val listeners = mutableListOf<(PlayerSlotEvent) -> Unit>()

    fun addListener(listener: (PlayerSlotEvent) -> Unit) {
        listeners.add(listener)
    }

    /** Joystick id of [player]'s pad, or -1 when the slot is empty or out of range. */
    fun joystick(player: Int): Int = jids.getOrNull(player) ?: NO_PAD

    fun isConnected(player: Int): Boolean = joystick(player) != NO_PAD

    /** The player seated on pad [jid], or -1. */
    fun playerOf(jid: Int): Int = jids.indexOf(jid)

    val connectedCount: Int get() = jids.count { it != NO_PAD }

    /** Slot 0's pad, else the lowest seated pad: the single-player pad. -1 when no player has one. */
    fun primaryJoystick(): Int = jids.firstOrNull { it != NO_PAD } ?: NO_PAD

    /** Seats [jid] in the lowest empty slot; the player, or -1 when every slot is taken (the pad waits). */
    fun connect(jid: Int, name: String? = null): Int {
        if (jid < 0 || playerOf(jid) >= 0 || jid in waiting) return playerOf(jid)
        val player = jids.indexOf(NO_PAD)
        if (player < 0) {
            waiting.add(jid)
        } else {
            jids[player] = jid
            PlayerSlotEvent(player, jid, true, name).let { e -> listeners.toList().forEach { it(e) } }
        }
        return player
    }

    /** Empties [jid]'s slot (the player's input goes neutral); the player who lost it, or -1. */
    fun disconnect(jid: Int): Int {
        waiting.remove(jid)
        val player = playerOf(jid)
        if (player < 0) return NO_PAD
        jids[player] = NO_PAD
        PlayerSlotEvent(player, jid, false, null).let { e -> listeners.toList().forEach { it(e) } }
        return player
    }

    /**
     * Seats connected pad [jid] on [player]: a pad seated elsewhere swaps seats with [player]'s; a waiting pad takes
     * the seat and [player]'s old pad waits. False when [player] is out of range or [jid] is not a connected pad.
     */
    fun assign(player: Int, jid: Int): Boolean {
        val from = playerOf(jid)
        return when {
            player !in jids.indices -> false
            from >= 0 -> swap(player, from)
            jid !in waiting -> false
            else -> seatWaiting(player, jid)
        }
    }

    private fun seatWaiting(player: Int, jid: Int): Boolean {
        waiting.remove(jid)
        val old = jids[player]
        jids[player] = jid
        if (old != NO_PAD) waiting.add(old)
        return true
    }

    fun swap(a: Int, b: Int): Boolean {
        if (a !in jids.indices || b !in jids.indices) return false
        jids[a] = jids[b].also { jids[b] = jids[a] }
        return true
    }

    private companion object {
        const val NO_PAD = -1
    }
}
