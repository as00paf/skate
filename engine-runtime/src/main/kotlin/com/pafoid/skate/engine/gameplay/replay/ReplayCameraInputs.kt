package com.pafoid.skate.engine.gameplay.replay

import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputReader
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.MouseButtons
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import kotlin.math.abs

/** Fills one frame of [ReplayCameraInput]. */
fun interface ReplayCameraInputSource {
    fun read(out: ReplayCameraInput)
}

/** Replay actions, in the gameplay context: replay mode leaves the context stack as it is. */
object ReplayActions {
    /** Switches the replay camera. Default: X, gamepad Y (C and Back still switch the game's cameras outside it). */
    const val CYCLE = "replay.camera"

    /** Watches the replay of the last moments, or leaves it. Default: Y. The pause menu's Replay screen comes later. */
    const val TOGGLE = "replay.toggle"

    /** Leaves a binding the user or the input domain already made untouched. */
    fun bindDefaults(map: ActionMap) {
        if (map.definition(CYCLE) == null) {
            map.define(ActionDefinition(CYCLE, InputContext.GAMEPLAY, "Replay", defaults = listOf(
                ActionBinding.Key('X'.code), ActionBinding.GamepadButton(GamepadConstants.BUTTON_Y))))
        }
        if (map.definition(TOGGLE) == null) {
            val keys = listOf(ActionBinding.Key('Y'.code))
            map.define(ActionDefinition(TOGGLE, InputContext.GAMEPLAY, "Replay", defaults = keys))
        }
    }
}

/**
 * Replay camera input from the keyboard, mouse and first gamepad: WASD with Q/E and Shift fly, the mouse looks while
 * the right button is held and its wheel zooms; the left stick and the triggers fly, the right stick looks, the
 * bumpers zoom and the left stick button goes fast. [ReplayActions.CYCLE] switches the mode, [ReplayActions.TOGGLE]
 * enters or leaves the replay.
 */
class ReaderReplayCameraInput(
    private val reader: InputReader,
    private val stickDeadZone: Float = 0.15f,
) : ReplayCameraInputSource {

    override fun read(out: ReplayCameraInput) {
        out.clear()
        if (reader.isMouseButtonDown(MouseButtons.RIGHT)) out.mouseLook.set(reader.mouseDeltaX(), reader.mouseDeltaY())
        out.move.set(axis(Keys.D, Keys.A), axis(Keys.E, Keys.Q), axis(Keys.W, Keys.S))
        out.fast = reader.isKeyDown(Keys.LEFT_SHIFT)
        out.zoom = reader.scrollY()
        out.cycle = reader.wasActionPressed(ReplayActions.CYCLE)
        out.toggle = reader.wasActionPressed(ReplayActions.TOGGLE)
        if (!reader.isGamepadConnected()) return
        out.stickLook.set(stick(GamepadConstants.AXIS_RIGHT_X), stick(GamepadConstants.AXIS_RIGHT_Y))
        out.move.add(
            stick(GamepadConstants.AXIS_LEFT_X),
            trigger(GamepadConstants.AXIS_RIGHT_TRIGGER) - trigger(GamepadConstants.AXIS_LEFT_TRIGGER),
            -stick(GamepadConstants.AXIS_LEFT_Y),
        )
        out.move.set(out.move.x.coerceIn(-1f, 1f), out.move.y.coerceIn(-1f, 1f), out.move.z.coerceIn(-1f, 1f))
        if (reader.wasGamepadButtonPressed(GamepadConstants.BUTTON_RB)) out.zoom += 1f
        if (reader.wasGamepadButtonPressed(GamepadConstants.BUTTON_LB)) out.zoom -= 1f
        out.fast = out.fast || reader.isGamepadButtonDown(GamepadConstants.BUTTON_LS)
    }

    private fun axis(plus: Int, minus: Int) =
        (if (reader.isKeyDown(plus)) 1f else 0f) - (if (reader.isKeyDown(minus)) 1f else 0f)

    private fun stick(axis: Int): Float = reader.gamepadAxis(axis).let { if (abs(it) < stickDeadZone) 0f else it }

    /** GLFW triggers rest at -1. */
    private fun trigger(axis: Int): Float {
        val pull = (reader.gamepadAxis(axis) + 1f) * 0.5f
        return if (pull < stickDeadZone) 0f else pull
    }
}
