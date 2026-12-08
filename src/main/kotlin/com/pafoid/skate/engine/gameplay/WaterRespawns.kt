package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.ecs.components.PlayerController

/**
 * Bail-and-respawn rules for a player (GPL-32, GPL-40d). [enter] reacts to `WaterEntered` according to the player's
 * [PlayerController.waterResponse]; [tick] counts the bail down and says when to respawn. The countdown is the
 * component's [PlayerController.respawnIn], so it is visible in the inspector; `RespawnSystem` moves the body.
 */
object WaterRespawns {

    /**
     * Bails [controller] if its policy says so and it is not bailing already; true when a respawn is now pending.
     * The wait is the longer of [PlayerController.respawnDelay] and [bail] (the game's bail time, 0 = none). [force]
     * bails whatever the policy (a swimmer out of breath, GPL-29 §6A).
     */
    fun enter(controller: PlayerController, bail: () -> Float = { 0f }): Boolean = enter(controller, false, bail)

    /** [enter], bailing whatever the policy when [force]. */
    fun enter(controller: PlayerController, force: Boolean, bail: () -> Float = { 0f }): Boolean {
        if ((!force && controller.waterResponse != WaterResponse.BAIL) || isPending(controller)) return false
        controller.respawnIn = maxOf(controller.respawnDelay, bail()).coerceAtLeast(0f)
        return true
    }

    fun isPending(controller: PlayerController) = !controller.respawnIn.isNaN()

    /** Advances [controller]'s countdown by [dt]; true (once) when it must respawn now. */
    fun tick(controller: PlayerController, dt: Float): Boolean {
        if (!isPending(controller)) return false
        val left = controller.respawnIn - dt
        if (left > 0f) {
            controller.respawnIn = left
            return false
        }
        controller.respawnIn = Float.NaN
        return true
    }

    /** Forgets [controller]'s pending respawn (scene change, Play start). */
    fun clear(controller: PlayerController) {
        controller.respawnIn = Float.NaN
    }
}
