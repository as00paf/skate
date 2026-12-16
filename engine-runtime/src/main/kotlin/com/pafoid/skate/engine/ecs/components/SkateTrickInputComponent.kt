package com.pafoid.skate.engine.ecs.components
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.gameplay.skate.input.ControlScheme
import com.pafoid.skate.engine.gameplay.skate.input.ControlSchemes
import com.pafoid.skate.engine.gameplay.skate.input.ControlTuning
import com.pafoid.skate.engine.gameplay.skate.input.SkateControls
import com.pafoid.skate.engine.gameplay.skate.input.SkateTrickInput
import com.pafoid.skate.engine.gameplay.skate.prefabs.Skater
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/** Nothing but [schemeId] and [controlsPath] is saved. */
@Serializable
class SkateTrickInputComponent(
    /** Blank = the scheme the player picked in the pause menu. */
    var schemeId: String = "",
    /** Its `controls` section tunes each scheme's thresholds; by default the skater config, so the project's copy applies. */
    @AssetRef(AssetFolder.DATA, endsWith = ".character.json") var controlsPath: String = Skater.CONFIG_PATH,
) : Component() {

    @Transient var reader: SkateTrickInput = SkateTrickInput()

    @Transient var frame: SkateTrickInput.Frame = SkateTrickInput.Frame()

    /** Loaded on first use after a reset. */
    @Transient private var tuned: Map<String, ControlScheme>? = null

    /** [schemeId] when it names one, else the pause menu's choice. */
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
