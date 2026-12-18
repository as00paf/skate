package com.pafoid.skate.engine.events

sealed class InputEvent(eventName: String) : Event(eventName)

/** Edge of an action, published only for actions defined with `publishEvents = true`. */
enum class ActionPhase { STARTED, CANCELED }

/** [action] went down ([ActionPhase.STARTED], with its value) or up ([ActionPhase.CANCELED], value 0). */
data class ActionEvent(val action: String, val phase: ActionPhase, val value: Float) : InputEvent("input.action")

data class GamepadConnected(val jid: Int, val name: String?) : InputEvent("input.gamepad_connected")
data class GamepadDisconnected(val jid: Int) : InputEvent("input.gamepad_disconnected")

/**
 * Local player [player] (0-based) got pad [jid] when it connected; pads plugged in before the first scene are seated
 * without one (`InputSystem.players.isConnected` tells).
 */
data class PlayerDeviceConnected(val player: Int, val jid: Int, val name: String?) :
    InputEvent("input.player_connected")

/** Local player [player] lost pad [jid]: their input stays neutral until a pad connects; the game decides the rest. */
data class PlayerDeviceLost(val player: Int, val jid: Int) : InputEvent("input.player_lost")
