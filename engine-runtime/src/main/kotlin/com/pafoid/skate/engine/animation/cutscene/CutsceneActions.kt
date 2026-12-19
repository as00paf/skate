package com.pafoid.skate.engine.animation.cutscene

import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.listeners.GamepadConstants

object CutsceneActions {
    /** Default: Enter, gamepad Start. */
    const val SKIP = "cutscene.skip"

    /** Default: V. Only a cutscene whose playActionId names it reacts. */
    const val PLAY = "cutscene.play"

    private const val KEY_ENTER = 257

    fun bindDefaults(map: ActionMap) {
        if (map.definition(PLAY) == null) {
            val keys = listOf(ActionBinding.Key('V'.code))
            map.define(ActionDefinition(PLAY, InputContext.GAMEPLAY, "Cutscene", defaults = keys))
        }
        if (map.definition(SKIP) != null) return
        map.define(ActionDefinition(SKIP, InputContext.GAMEPLAY, "Cutscene", defaults = listOf(
            ActionBinding.Key(KEY_ENTER), ActionBinding.GamepadButton(GamepadConstants.BUTTON_START))))
    }
}
