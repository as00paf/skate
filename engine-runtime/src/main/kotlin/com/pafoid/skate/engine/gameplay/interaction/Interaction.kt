package com.pafoid.skate.engine.gameplay.interaction

import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.listeners.GamepadConstants

object Interaction {
    const val ACTION = "interact"

    const val PRESET = "interaction"

    const val PICKUP = "pickup"

    /** On an object with an `InventoryComponent`, using it publishes `ContainerOpened`. */
    const val OPEN = "open"

    /** Not E or gamepad X: E toggles mounting and X is a skate flip, in the same context, so one press would do both. */
    fun bindDefaults(map: ActionMap) {
        if (map.definition(ACTION) != null) return
        map.define(ActionDefinition(ACTION, InputContext.GAMEPLAY, "Actions", defaults = listOf(
            ActionBinding.Key('F'.code), ActionBinding.GamepadButton(GamepadConstants.BUTTON_DPAD_UP))))
    }
}
