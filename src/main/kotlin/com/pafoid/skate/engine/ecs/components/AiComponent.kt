package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.gameplay.ai.AiBrain
import com.pafoid.skate.engine.gameplay.ai.AiState
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.jvm.Transient as JvmTransient

/**
 * An enemy brain: on a character with a Health, a Nav Agent (character mode, AI input) and a Player
 * Controller, it sees and hears, picks a target of another [faction], and patrols, chases, attacks with the
 * character's own Attacks, or flees (`AiSystem`). Its tuning is its [tuningAsset] (an `.aiprofile` profile); a value changed
 * in [tuning] overrides the profile's. Sight is checked [perceptionHz] times a second. Dead, it goes ragdoll (with a
 * Ragdoll) and is removed [removeAfterDeath] s later (negative: never). [debugDraw] draws its senses.
 */
@Serializable
class AiComponent(
    @field:AssetRef(AssetFolder.DATA, endsWith = ".aiprofile") var tuningAsset: String = "",
    var faction: String = "enemy",
    var tuning: AiProfile = AiProfile(),
    @Range(min = 1.0, max = 60.0) var perceptionHz: Float = 10f,
    @Range(min = -1.0, max = 600.0) var removeAfterDeath: Float = 5f,
    var debugDraw: Boolean = false,
) : Component() {

    /** What it is doing now. */
    @Transient @Readout var state: AiState = AiState.IDLE

    /** Seconds in [state]. */
    @Transient @Readout var stateTime: Float = 0f

    /** Name of the object it is after (blank: none). */
    @Transient @Readout var targetName: String = ""

    /** It sees its target now. */
    @Transient @Readout var seesTarget: Boolean = false

    /** Where it last knew its target to be (x, y, z). */
    @Transient @Readout val lastKnownPosition: FloatArray = FloatArray(3)

    /** The object it is after; null with none. */
    @Transient @JvmTransient var target: GameObject? = null

    @Transient @JvmTransient val brain = AiBrain()

    /** Makes [target] its target at once, as when hit by it or alerted by an ally. */
    fun alert(target: GameObject) {
        brain.given = target
    }

    /**
     * Enters [state] on the next update, whatever the senses say (again when it is the current one); the brain carries
     * on from there. Not [AiState.DEAD]: health decides that.
     */
    fun forceState(state: AiState) {
        if (state != AiState.DEAD) brain.forced = state
    }

    override fun reset() {
        state = AiState.IDLE
        stateTime = 0f
        targetName = ""
        seesTarget = false
        lastKnownPosition.fill(0f)
        target = null
        brain.clear()
    }
}
