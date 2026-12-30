package com.pafoid.skate.engine.gameplay.skate.input
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputContext

/**
 * Their own [CONTEXT] is held above `gameplay` while riding, so W A S D, Space and Ctrl ride the board instead of walking,
 * jumping and crouching. A scheme leaves the actions it does not use unbound.
 */
object SkateActions {
    val CONTEXT = InputContext("skate")

    const val PUSH = "skate.push"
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

    const val CATEGORY = "Skate"

    val ids: List<String> = listOf(PUSH, BRAKE, MANUAL, OLLIE, FLIP, TRICK_X, TRICK_Y, FRONT_X, FRONT_Y, STEER, LEAN)

    /** Actions already defined that way are left alone; the player's own bindings are kept across schemes. */
    fun register(map: ActionMap, scheme: ControlScheme = SkateControls.scheme): ActionMap {
        for (id in ids) {
            val wanted = ActionDefinition(
                id, CONTEXT, CATEGORY, defaults = scheme.bindings[id].orEmpty(), gestureKey = scheme.gestures[id],
            )
            if (map.definition(id) != wanted) map.define(wanted)
        }
        return map
    }
}
