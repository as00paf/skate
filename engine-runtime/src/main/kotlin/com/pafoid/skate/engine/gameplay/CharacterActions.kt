package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionKind
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.Keys

/** Ids are stable so saved binding profiles keep loading. */
object CharacterActions {
    const val MOVE_X = "moveX"
    const val MOVE_Y = "moveY"
    const val LOOK_X = "lookX"
    const val LOOK_Y = "lookY"
    const val JUMP = "jump"
    const val SPRINT = "sprint"
    const val CROUCH = "crouch"

    const val TOGGLE_MOUNT = "toggle_mount"

    /**
     * Gamepad Y is shared with [TOGGLE_MOUNT] on purpose: the toggle acts only when riding, carrying or in range of the
     * mount, the recall only otherwise. R is shared with the weapon reload: with a weapon in hand the press reloads,
     * without one it recalls.
     */
    const val RECALL_MOUNT = "mount.recall"

    val ids: List<String> = listOf(MOVE_X, MOVE_Y, LOOK_X, LOOK_Y, JUMP, SPRINT, CROUCH, TOGGLE_MOUNT, RECALL_MOUNT)

    /** Existing definitions and their bindings are kept. */
    fun register(map: ActionMap): ActionMap {
        val g = InputContext.GAMEPLAY
        fun def(id: String, category: String, vararg defaults: ActionBinding, kind: ActionKind = ActionKind.BUTTON) {
            if (map.definition(id) != null) return
            map.define(ActionDefinition(id, g, category, defaults = defaults.toList(), kind = kind))
        }
        val axis = ActionKind.AXIS
        def(
            MOVE_X, "Movement",
            ActionBinding.Key(Keys.D), ActionBinding.Key(Keys.A, -1f), ActionBinding.GamepadAxis(0), kind = axis,
        )
        def(
            MOVE_Y, "Movement",
            ActionBinding.Key(Keys.W), ActionBinding.Key(Keys.S, -1f), ActionBinding.GamepadAxis(1, -1f), kind = axis,
        )
        def(LOOK_X, "Camera", ActionBinding.GamepadAxis(2), kind = axis)
        def(LOOK_Y, "Camera", ActionBinding.GamepadAxis(3, -1f), kind = axis)
        def(JUMP, "Actions", ActionBinding.Key(Keys.SPACE), ActionBinding.GamepadButton(0))
        def(SPRINT, "Actions", ActionBinding.Key(Keys.LEFT_SHIFT), ActionBinding.GamepadAxis(4))
        def(CROUCH, "Actions", ActionBinding.Key(Keys.LEFT_CONTROL), ActionBinding.GamepadButton(4))
        def(TOGGLE_MOUNT, "Actions", ActionBinding.Key(Keys.E), ActionBinding.GamepadButton(3))
        def(RECALL_MOUNT, "Actions", ActionBinding.Key(Keys.R), ActionBinding.GamepadButton(3))
        return map
    }
}
