package com.pafoid.skate.game.player

import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.game.input.ControlScheme
import com.pafoid.skate.game.input.ControlSchemes
import com.pafoid.skate.game.input.ControlTuning
import com.pafoid.skate.game.prefabs.Skater
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.ecs.components.AssetRef
import com.pafoid.skate.game.input.SkateControls
import com.pafoid.skate.game.input.SkateTrickInput
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * How the skater's tricks are read from input (GPL-21, GPL-40e): the control scheme, and the trick reader's state
 * (stick history, flick recognizer, press edges) with this frame's result. `SkateIntentSystem` runs the reader; the
 * frame goes into the skater's intent. Nothing but [schemeId] and [controlsPath] is saved.
 */
@Serializable
class SkateTrickInputComponent(
    /** Control scheme id (`ControlSchemes`); blank = the scheme the player picked in the pause menu. */
    var schemeId: String = "",
    /**
     * Character config whose `controls` section tunes each scheme's trick and flick thresholds (GPL-35): by default
     * the skater config, so the project's copy applies. Read when the game starts. Its picker offers only
     * `.character.json` files (GPL-58).
     */
    @AssetRef(AssetFolder.DATA, endsWith = ".character.json") var controlsPath: String = Skater.CONFIG_PATH,
) : Component() {

    /** Reader state: the recent stick history and the gesture in progress. */
    @Transient var reader: SkateTrickInput = SkateTrickInput()

    /** This frame's trick request and the stick the scheme steers with. */
    @Transient var frame: SkateTrickInput.Frame = SkateTrickInput.Frame()

    /** The shipped schemes with this project's thresholds ([controlsPath]), loaded on first use after a reset. */
    @Transient private var tuned: Map<String, ControlScheme>? = null

    /** The scheme in use: [schemeId] when it names one, else the pause menu's choice, with the tuned thresholds. */
    val scheme: ControlScheme
        get() {
            val base = schemeId.takeIf { it.isNotBlank() }?.let(ControlSchemes::byId) ?: SkateControls.scheme
            val schemes = tuned ?: ControlTuning.load(controlsPath).also { tuned = it }
            return schemes[base.id] ?: base
        }

    override fun reset() {
        reader = SkateTrickInput()
        frame = SkateTrickInput.Frame()
        tuned = null
    }
}
