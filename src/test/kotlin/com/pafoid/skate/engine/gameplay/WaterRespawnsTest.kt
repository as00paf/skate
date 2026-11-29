package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.ecs.components.PlayerController
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** GPL-32, GPL-40d: bail-and-respawn rules for players entering water; the countdown is the controller's. */
class WaterRespawnsTest {

    private class Bailer(private val delay: Float) {
        var bails = 0
        fun bail(): Float = delay.also { bails++ }
    }

    private fun player(response: WaterResponse, delay: Float = 1f, respawnDelay: Float = 0f) =
        PlayerController(waterResponse = response, respawnDelay = respawnDelay) to Bailer(delay)

    @Test
    fun WaterRespawn_NonePolicyIgnoresWater() {
        val (controller, behavior) = player(WaterResponse.NONE)
        assertFalse(WaterRespawns.enter(controller, behavior::bail))
        assertFalse(WaterRespawns.tick(controller, 10f))
        assertEquals(0, behavior.bails)
    }

    @Test
    fun WaterRespawn_BailPolicyBailsThenRespawnsOnceAfterTheDelay() {
        val (controller, behavior) = player(WaterResponse.BAIL, delay = 1f)
        assertTrue(WaterRespawns.enter(controller, behavior::bail))
        assertEquals(1, behavior.bails)
        assertFalse(WaterRespawns.tick(controller, 0.6f))
        assertTrue(WaterRespawns.isPending(controller))
        assertEquals(0.4f, controller.respawnIn, 1e-6f)
        assertTrue(WaterRespawns.tick(controller, 0.6f))
        assertFalse(WaterRespawns.isPending(controller))
        assertFalse(WaterRespawns.tick(controller, 0.6f), "respawns only once")
    }

    @Test
    fun WaterRespawn_EnteringAgainWhileBailingDoesNotRestartTheBail() {
        val (controller, behavior) = player(WaterResponse.BAIL, delay = 1f)
        WaterRespawns.enter(controller, behavior::bail)
        WaterRespawns.tick(controller, 0.9f)
        assertFalse(WaterRespawns.enter(controller, behavior::bail))
        assertEquals(1, behavior.bails)
        assertTrue(WaterRespawns.tick(controller, 0.2f))
    }

    @Test
    fun WaterRespawn_NoBailRespawnsOnTheNextTickAndClearForgets() {
        val (controller, behavior) = player(WaterResponse.BAIL, delay = 0f)
        WaterRespawns.enter(controller, behavior::bail)
        assertTrue(WaterRespawns.tick(controller, 0.016f))
        WaterRespawns.enter(controller, behavior::bail)
        WaterRespawns.clear(controller)
        assertFalse(WaterRespawns.tick(controller, 0.016f))
    }

    @Test
    fun WaterRespawn_RespawnDelayIsAMinimumOverTheBehaviorsBail() {
        val (onFoot, quick) = player(WaterResponse.BAIL, delay = 0f, respawnDelay = 0.5f)
        WaterRespawns.enter(onFoot, quick::bail)
        assertFalse(WaterRespawns.tick(onFoot, 0.3f), "waits the respawn delay though the behavior has no bail")
        assertTrue(WaterRespawns.tick(onFoot, 0.3f))

        val (riding, slow) = player(WaterResponse.BAIL, delay = 2f, respawnDelay = 0.5f)
        WaterRespawns.enter(riding, slow::bail)
        assertFalse(WaterRespawns.tick(riding, 1f), "a longer behavior bail wins")
        assertTrue(WaterRespawns.tick(riding, 1.1f))
    }

    @Test
    fun WaterRespawn_ResetClearsThePendingRespawn() {
        val (controller, behavior) = player(WaterResponse.BAIL)
        WaterRespawns.enter(controller, behavior::bail)
        controller.reset()
        assertFalse(WaterRespawns.isPending(controller))
    }
}
