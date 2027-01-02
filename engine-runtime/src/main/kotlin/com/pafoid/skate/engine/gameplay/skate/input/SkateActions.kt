package com.pafoid.skate.engine.gameplay.skate.input
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionKind
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputScheme

/**
 * Their own [CONTEXT] is held above `gameplay` while riding, so the gamepad's sticks and buttons ride the board instead
 * of walking and jumping. Only a gamepad plays them ([ActionDefinition.device]). A scheme leaves the actions it does
 * not use unbound; a script or a test can still drive them.
 */
object SkateActions {
    val CONTEXT = InputContext("skate")

    /** With the right foot. */
    const val PUSH = "skate.push"
    const val PUSH_LEFT = "skate.pushLeft"
    const val BRAKE = "skate.brake"
    const val MANUAL = "skate.manual"
    const val OLLIE = "skate.ollie"
    /** Combined with a direction, in the air. */
    const val FLIP = "skate.flip"
    /** Trick stick (Flick-it) or back foot (Feet). */
    const val TRICK_X = "skate.trickX"
    const val TRICK_Y = "skate.trickY"
    /** Feet. */
    const val FRONT_X = "skate.frontX"
    const val FRONT_Y = "skate.frontY"
    /** -1 left, +1 right. */
    const val STEER = "skate.steer"
    /** Forward +1: nose manual, nosegrind; back -1. */
    const val LEAN = "skate.lean"

    /** Hold the board with that hand in the air. */
    const val GRAB_LEFT = "skate.grabLeft"
    const val GRAB_RIGHT = "skate.grabRight"

    const val CATEGORY = "Skate"

    private val sticks = setOf(TRICK_X, TRICK_Y, FRONT_X, FRONT_Y, STEER, LEAN)

    val ids: List<String> = listOf(PUSH, PUSH_LEFT, BRAKE, MANUAL, OLLIE, FLIP, GRAB_LEFT, GRAB_RIGHT) + sticks

    /** Actions already defined that way are left alone; the player's own bindings are kept across schemes. */
    fun register(map: ActionMap, scheme: ControlScheme = SkateControls.scheme): ActionMap {
        for (id in ids) {
            val wanted = ActionDefinition(
                id, CONTEXT, CATEGORY, defaults = scheme.bindings[id].orEmpty(), gestureKey = scheme.gestures[id],
                kind = if (id in sticks) ActionKind.AXIS else ActionKind.BUTTON, device = InputScheme.GAMEPAD,
            )
            if (map.definition(id) != wanted) map.define(wanted)
        }
        return map
    }
}
