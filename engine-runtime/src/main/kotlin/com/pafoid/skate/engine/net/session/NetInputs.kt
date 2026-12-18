package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputReader
import com.pafoid.skate.engine.input.RawInput
import com.pafoid.skate.engine.net.NetActionFrame
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.NetInputCodec

/**
 * Per-player input over the network ([NetConfig.netActions]). Every client samples its local actions once per fixed
 * step and sends them on the input channel; the host reads each player's with [reader], the same action reads as
 * `ctx.input` and the local player readers of [com.pafoid.skate.engine.input.LocalPlayers]. The local player's
 * reader is the local input itself.
 */
class NetInputs internal constructor(
    private val link: SessionLink,
    private val players: NetPlayers,
    private val config: () -> NetConfig,
    private val local: () -> InputReader?,
) {
    private val remote = HashMap<Int, RemotePlayerInput>()
    private var sent = NetActionFrame(0)
    private var tapped = BooleanArray(0)
    private var indexed: List<String> = emptyList()
    private var index: Map<String, Int> = emptyMap()

    /**
     * [playerId]'s actions: the local input for the local player; on the host, a remote player's last sampled
     * actions (neutral until the first arrive). Null for an unknown player, for other players on a client and for
     * the local player when the game has no input.
     */
    fun reader(playerId: Int): InputReader? = when {
        playerId == players.local.id -> local()
        link.isClient || players[playerId] == null -> null
        else -> remote.getOrPut(playerId) { RemotePlayerInput() }
    }

    /** Client, once per frame: remembers presses between two fixed steps so a short tap still reaches the host. */
    internal fun frame() {
        val reader = local() ?: return
        val actions = config().netActions
        if (tapped.size != actions.size) tapped = BooleanArray(actions.size)
        actions.forEachIndexed { i, a -> if (reader.wasActionPressed(a)) tapped[i] = true }
    }

    /** Client, once per fixed step after the poll: samples the local actions and sends them to the host. */
    internal fun sample() {
        val client = link.client ?: return
        val actions = config().netActions
        val reader = local()
        if (!link.synced || actions.isEmpty() || reader == null) return
        if (sent.count != actions.size) sent = NetActionFrame(actions.size)
        if (tapped.size != actions.size) tapped = BooleanArray(actions.size)
        actions.forEachIndexed { i, a ->
            val down = reader.isActionDown(a) || tapped[i]
            sent.pressed[i] = down && !sent.down[i]
            sent.down[i] = down
            sent.values[i] = reader.actionValue(a)
        }
        tapped.fill(false)
        client.sendInput(NetInputCodec.encode(sent))
    }

    /** Host, once per fixed step before the inputs are applied: presses last one step; players who left go. */
    internal fun beginStep() {
        remote.keys.retainAll { players[it] != null }
        remote.values.forEach { it.frame.pressed.fill(false) }
    }

    /** Host: [playerId]'s input for this step. */
    internal fun receive(playerId: Int, payload: ByteArray) {
        if (players[playerId] == null) return
        val input = remote.getOrPut(playerId) { RemotePlayerInput() }
        if (!NetInputCodec.decode(payload, input.frame)) link.log("input from player $playerId refused: malformed")
    }

    internal fun reset() {
        remote.clear()
        sent = NetActionFrame(0)
        tapped = BooleanArray(0)
    }

    private fun indexOf(action: String): Int {
        val actions = config().netActions
        if (actions !== indexed) {
            indexed = actions
            index = actions.withIndex().associate { it.value to it.index }
        }
        return index[action] ?: -1
    }

    /** A remote player's actions on the host. They own no keyboard or mouse: those reads are always false or 0. */
    private inner class RemotePlayerInput : InputReader, RawInput by NoDevices {
        var frame = NetActionFrame(config().netActions.size)
            get() {
                val n = config().netActions.size
                if (field.count != n) field = NetActionFrame(n)
                return field
            }

        private fun at(action: String): Int = indexOf(action).takeIf { it in 0 until frame.count } ?: -1

        override fun actionValue(name: String): Float = at(name).let { if (it < 0) 0f else frame.values[it] }
        override fun isActionDown(name: String): Boolean = at(name).let { it >= 0 && frame.down[it] }
        override fun wasActionPressed(name: String): Boolean = at(name).let { it >= 0 && frame.pressed[it] }
        override fun isContextActive(context: InputContext): Boolean = false
    }
}

/** No keyboard, mouse or gamepad: everything released and 0. */
@Suppress("TooManyFunctions") // one neutral override per RawInput member; the count is the interface's
private object NoDevices : RawInput {
    override fun isKeyDown(key: Int): Boolean = false
    override fun wasKeyPressed(key: Int): Boolean = false
    override fun isMouseButtonDown(button: Int): Boolean = false
    override fun wasMouseButtonPressed(button: Int): Boolean = false
    override fun mouseX(): Float = 0f
    override fun mouseY(): Float = 0f
    override fun mouseDeltaX(): Float = 0f
    override fun mouseDeltaY(): Float = 0f
    override fun scrollY(): Float = 0f
    override fun isGamepadConnected(pad: Int): Boolean = false
    override fun gamepadAxis(axis: Int, pad: Int): Float = 0f
    override fun isGamepadButtonDown(button: Int, pad: Int): Boolean = false
    override fun wasGamepadButtonPressed(button: Int, pad: Int): Boolean = false
}
