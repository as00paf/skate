package com.pafoid.skate.engine.input

/**
 * Keys, mouse buttons and gamepads an [InputTimeline] holds. [ProviderRawInput] reads them together with the real
 * devices, so everything above it (bindings, [BindingListener], menus, scripts) sees them as presses of the player.
 */
class ScriptedDevices {
    private data class Held(val source: ActionBinding, val pad: Int)

    private val held = HashMap<Held, Float>()
    private val taps = HashSet<Held>()
    private var heldBefore: Set<Held> = emptySet()

    /** Gamepads that count as connected, from the first one. */
    var pads: Int = 0

    /** Lets go of last frame's taps; call once per frame, before [apply]. */
    fun nextFrame() {
        heldBefore = held.keys.toSet()
        held.keys.removeAll(taps)
        taps.clear()
    }

    /** Presses or releases [source] (scale 1, or -1 for the negative direction of an axis), on [pad] for a gamepad. */
    fun apply(source: ActionBinding, pad: Int, input: TimelineInput) {
        val key = Held(source, pad)
        val amount = when (input) {
            is TimelineInput.Value -> input.value
            is TimelineInput.Press -> if (input.down) 1f else 0f
            TimelineInput.Tap -> 1f
            is TimelineInput.Text -> return
        }
        if (input == TimelineInput.Tap) taps.add(key) else taps.remove(key)
        if (amount == 0f) held.remove(key) else held[key] = amount
    }

    fun isDown(source: ActionBinding, pad: Int = 0): Boolean = held.isNotEmpty() && Held(source, pad) in held

    /** True on the first frame [source] is down. */
    fun wasPressed(source: ActionBinding, pad: Int = 0): Boolean =
        isDown(source, pad) && Held(source, pad) !in heldBefore

    /** The scripted push of [axis], or [real] when there is none. */
    fun axis(axis: Int, pad: Int, real: Float): Float {
        if (held.isEmpty()) return real
        val push = amount(axis, 1f, pad) - amount(axis, -1f, pad)
        return if (push != 0f) push else real
    }

    private fun amount(axis: Int, direction: Float, pad: Int): Float =
        held[Held(ActionBinding.GamepadAxis(axis, direction), pad)] ?: 0f

    /** Lets go of everything and disconnects the scripted gamepads. */
    fun clear() {
        held.clear()
        taps.clear()
        heldBefore = emptySet()
        pads = 0
    }
}
