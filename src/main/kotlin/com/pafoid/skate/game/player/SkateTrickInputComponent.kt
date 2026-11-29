package com.pafoid.skate.game.player

import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.game.input.ControlScheme
import com.pafoid.skate.game.input.ControlSchemes
import com.pafoid.skate.game.input.SkateControls
import com.pafoid.skate.game.input.SkateTrickInput
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * How the skater's tricks are read from input (GPL-21, GPL-40e): the control scheme, and the trick reader's state
 * (stick history, flick recognizer, press edges) with this frame's result. `SkateIntentSystem` runs the reader; the
 * frame goes into the skater's intent. Nothing but [schemeId] is saved.
 */
@Serializable
class SkateTrickInputComponent(
    /** Control scheme id (`ControlSchemes`); blank = the scheme the player picked in the pause menu. */
    var schemeId: String = "",
) : Component() {

    /** Reader state: the recent stick history and the gesture in progress. */
    @Transient var reader: SkateTrickInput = SkateTrickInput()

    /** This frame's trick request and the stick the scheme steers with. */
    @Transient var frame: SkateTrickInput.Frame = SkateTrickInput.Frame()

    /** The scheme in use: [schemeId] when it names one, else the pause menu's choice. */
    val scheme: ControlScheme get() = schemeId.takeIf { it.isNotBlank() }?.let(ControlSchemes::byId) ?: SkateControls.scheme

    override fun reset() {
        reader = SkateTrickInput()
        frame = SkateTrickInput.Frame()
    }
}
