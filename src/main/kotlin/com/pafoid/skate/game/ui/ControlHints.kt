package com.pafoid.skate.game.ui

import com.pafoid.skate.engine.gameplay.swim.SwimState
import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.engine.ui.GameOption
import com.pafoid.skate.game.input.ControlScheme
import com.pafoid.skate.game.player.SkateCharacter
import com.pafoid.skate.game.player.SkateState

/**
 * On-screen control hints (GPL-23 §6, GPL-47): what the rider can do now, in the selected scheme's terms and on the
 * active device only (INP-20: keyboard or gamepad, never both). One game string per scheme, situation and device,
 * `hint.<scheme id>.<situation>.<device>`; on foot and swimming (GPL-72: `swim` at the surface, `underwater` under it)
 * every scheme is the same, `hint.<situation>.<device>`. On by default; the
 * pause menu switches them off ([option]).
 */
object ControlHints {
    /** What the rider is doing, as far as the hints care. */
    enum class Situation(val id: String, val anyScheme: Boolean = false) {
        FOOT("foot", anyScheme = true), ROLL("ride"), AIR("air"), GRIND("grind"), MANUAL("manual"),
        SWIM("swim", anyScheme = true), UNDERWATER("underwater", anyScheme = true),
    }

    /** Id of the pause menu option and of its saved value. */
    const val OPTION_ID = "skate.hints"
    const val ON = "on"
    const val OFF = "off"

    @Volatile
    var enabled: Boolean = true
        private set

    fun option(): GameOption = GameOption(
        id = OPTION_ID,
        values = listOf(ON, OFF),
        default = ON,
        labelKey = { value -> "hints.$value" },
        apply = { enabled = it != OFF },
    )

    /** The situation of [rider], swimming as [swim] (null or NONE: not swimming), or null when there is nothing to hint (bailing). */
    fun situation(rider: SkateCharacter, swim: SwimState? = null): Situation? {
        if (swim != null && swim != SwimState.NONE) return if (swim.underwater || swim == SwimState.DIVE_IN) Situation.UNDERWATER else Situation.SWIM
        if (!rider.mounted) return Situation.FOOT
        return when (rider.current) {
            SkateState.IDLE, SkateState.PUSH, SkateState.RIDE -> Situation.ROLL
            SkateState.AIR -> Situation.AIR
            SkateState.GRIND -> Situation.GRIND
            SkateState.MANUAL -> Situation.MANUAL
            SkateState.BAIL -> null
        }
    }

    /** Game string of the hint for [situation] in [scheme] on [device] ("" when hints are off or there is no situation). */
    fun key(scheme: ControlScheme, situation: Situation?, device: InputScheme, on: Boolean = enabled): String = when {
        !on || situation == null -> ""
        situation.anyScheme -> "hint.${situation.id}.${deviceId(device)}"
        else -> "hint.${scheme.id}.${situation.id}.${deviceId(device)}"
    }

    fun deviceId(device: InputScheme): String = if (device == InputScheme.GAMEPAD) "gamepad" else "keyboard"
}
