package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.listeners.GamepadConstants

object CameraCycle {

    /** Default: C, gamepad Back/View. */
    const val ACTION = "camera.cycle"

    /** Leaves the input domain's own defaults untouched; the user may rebind it. */
    fun bindDefaults(map: ActionMap) {
        if (map.definition(ACTION) != null) return
        map.define(ActionDefinition(ACTION, InputContext.GAMEPLAY, "Camera", defaults = listOf(
            ActionBinding.Key('C'.code), ActionBinding.GamepadButton(GamepadConstants.BUTTON_BACK))))
    }

    /** Blanks dropped. */
    fun parseNames(list: String): List<String> = list.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    /** A camera outside the cycle (-1) goes to the first; an empty cycle gives -1. */
    fun next(current: Int, size: Int): Int = if (size <= 0) -1 else (current + 1).mod(size)
}
