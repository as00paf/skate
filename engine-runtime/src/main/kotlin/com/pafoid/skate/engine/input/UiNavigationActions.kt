package com.pafoid.skate.engine.input

import com.pafoid.skate.engine.input.listeners.GamepadConstants

/**
 * The engine's only built-in actions: menu navigation and pause in [InputContext.UI], used by the runtime UI and the
 * pause menu. Every input system starts with them ([ids]), so an input timeline (a scenario, `project.play`) may
 * press any of them. Gameplay actions are opt-in presets outside this package (e.g.
 * `engine.gameplay.CharacterActions`).
 */
object UiNavigationActions {
    const val CONFIRM = "ui.confirm"
    const val CANCEL = "ui.cancel"
    const val UP = "ui.up"
    const val DOWN = "ui.down"
    const val LEFT = "ui.left"
    const val RIGHT = "ui.right"
    const val NEXT = "ui.next"
    const val PREVIOUS = "ui.prev"

    /**
     * Opens and closes the pause menu, apart from [CANCEL] so gamepad B stays free for gameplay. Esc is bound to
     * both: in a dialog it backs out, in play it pauses.
     */
    const val PAUSE = "ui.pause"

    /** Every action [register] defines. */
    val ids: List<String> = listOf(CONFIRM, CANCEL, UP, DOWN, LEFT, RIGHT, NEXT, PREVIOUS, PAUSE)

    /** Defines the built-in UI actions that [map] does not have yet; existing definitions are kept. */
    fun register(map: ActionMap): ActionMap {
        val ui = InputContext.UI
        fun def(id: String, vararg defaults: ActionBinding, displayName: String? = null) {
            if (map.definition(id) == null) {
                val definition = ActionDefinition(
                    id, ui, "Navigation", displayName = displayName, defaults = defaults.toList(),
                )
                map.define(definition)
            }
        }
        def(CONFIRM, ActionBinding.Key(Keys.ENTER), ActionBinding.GamepadButton(GamepadConstants.BUTTON_A))
        def(CANCEL, ActionBinding.Key(Keys.ESCAPE), ActionBinding.GamepadButton(GamepadConstants.BUTTON_B))
        def(UP, ActionBinding.Key(Keys.UP), ActionBinding.GamepadButton(GamepadConstants.BUTTON_DPAD_UP))
        def(RIGHT, ActionBinding.Key(Keys.RIGHT), ActionBinding.GamepadButton(GamepadConstants.BUTTON_DPAD_RIGHT))
        def(DOWN, ActionBinding.Key(Keys.DOWN), ActionBinding.GamepadButton(GamepadConstants.BUTTON_DPAD_DOWN))
        def(LEFT, ActionBinding.Key(Keys.LEFT), ActionBinding.GamepadButton(GamepadConstants.BUTTON_DPAD_LEFT))
        def(NEXT, ActionBinding.Key(Keys.TAB), ActionBinding.GamepadButton(GamepadConstants.BUTTON_RB))
        def(PREVIOUS, ActionBinding.GamepadButton(GamepadConstants.BUTTON_LB))
        val start = ActionBinding.GamepadButton(GamepadConstants.BUTTON_START)
        def(PAUSE, ActionBinding.Key(Keys.ESCAPE), start, displayName = "Pause")
        return map
    }
}
