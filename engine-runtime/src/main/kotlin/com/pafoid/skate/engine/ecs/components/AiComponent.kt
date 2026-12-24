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
 * A value changed in [tuning] overrides the [tuningAsset] profile's. [removeAfterDeath] is in seconds; negative: never.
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

    @Transient @Readout var state: AiState = AiState.IDLE

    @Transient @Readout var stateTime: Float = 0f

    @Transient @Readout var targetName: String = ""

    @Transient @Readout var seesTarget: Boolean = false

    @Transient @Readout val lastKnownPosition: FloatArray = FloatArray(3)

    @Transient @JvmTransient var target: GameObject? = null

    @Transient @JvmTransient val brain = AiBrain()

    fun alert(target: GameObject) {
        brain.given = target
    }

    /** It sees nothing and stands still for [seconds]; a longer blindness goes on. */
    fun blind(seconds: Float) {
        brain.blindFor = maxOf(brain.blindFor, seconds)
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
