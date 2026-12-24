package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.gameplay.WaterResponse
import com.pafoid.skate.engine.gameplay.weapons.AimDownSights
import com.pafoid.skate.engine.getComponent
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.jvm.Transient as JvmTransient

@Serializable
class PlayerController(
    var waterResponse: WaterResponse = WaterResponse.NONE,
    /** Minimum seconds between a water bail and the respawn (a game's own bail may last longer). */
    @Range(min = 0.0) var respawnDelay: Float = 0f,
) : Component() {

    /** Seconds left before a pending respawn (NaN: none). */
    @Transient
    var respawnIn: Float = Float.NaN

    /**
     * Heading the player aims at (radians, 0 = +Z; NaN: none), set by a first-person camera's look. While
     * walking the body faces it whatever the move direction (strafing).
     */
    @Transient @Readout
    var aimYaw: Float = Float.NaN

    /** Pitch the player aims at (degrees, + down; NaN: level), set by a first-person camera's look; ranged rays follow it. */
    @Transient @Readout
    var aimPitch: Float = Float.NaN

    /** The weapon this character aims, written by `WeaponSystem`. */
    @Transient
    @JvmTransient
    val sights = AimDownSights()

    override fun reset() {
        sights.clear()
        respawnIn = Float.NaN
        aimYaw = Float.NaN
        aimPitch = Float.NaN
    }
}

/**
 * True when [go] has a [PlayerController] and its input is sampled from the local devices ([InputStateComponent.source]
 * `LOCAL`). A character waiting for Take Control (source `NONE`), driven over the network or by a script is not. A
 * player without an [InputStateComponent] counts as controlled, like the component's default source.
 */
fun isControlledCharacter(go: GameObject): Boolean =
    go.getComponent<PlayerController>() != null &&
        (go.getComponent<InputStateComponent>()?.source ?: InputSource.LOCAL) == InputSource.LOCAL
