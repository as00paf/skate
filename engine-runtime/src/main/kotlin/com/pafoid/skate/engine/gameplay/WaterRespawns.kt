package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.ecs.components.PlayerController

/** The countdown lives in [PlayerController.respawnIn] so the inspector shows it; `RespawnSystem` moves the body. */
object WaterRespawns {

    /** True when a respawn is now pending. Waits the longer of [PlayerController.respawnDelay] and [bail]. */
    fun enter(controller: PlayerController, bail: () -> Float = { 0f }): Boolean = enter(controller, false, bail)

    fun enter(controller: PlayerController, force: Boolean, bail: () -> Float = { 0f }): Boolean {
        if ((!force && controller.waterResponse != WaterResponse.BAIL) || isPending(controller)) return false
        controller.respawnIn = maxOf(controller.respawnDelay, bail()).coerceAtLeast(0f)
        return true
    }

    fun isPending(controller: PlayerController) = !controller.respawnIn.isNaN()

    /** True once, when it must respawn now. */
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

    fun clear(controller: PlayerController) {
        controller.respawnIn = Float.NaN
    }
}
