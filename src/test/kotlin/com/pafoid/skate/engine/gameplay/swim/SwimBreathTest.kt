package com.pafoid.skate.engine.gameplay.swim

import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.gameplay.WaterRespawns
import com.pafoid.skate.engine.gameplay.WaterResponse
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** GPL-68 (GPL-29 §6A): breath rules, without ECS. */
class SwimBreathTest {
    private val c = SwimComponent(breathSeconds = 10f, breathRefillRate = 5f, breathWarning = 0.3f)

    @Test
    fun Breath_DrainsWithTheHeadUnder_NotAtTheSurface() {
        assertEquals(1f, c.breathFraction, "full at the start")
        assertEquals(1f, SwimBreath.step(c, headUnder = false, dt = 1f), "at the surface: stays full")
        assertEquals(0.9f, SwimBreath.step(c, headUnder = true, dt = 1f), 1e-5f)
        repeat(20) { SwimBreath.step(c, headUnder = true, dt = 1f) }
        assertEquals(0f, c.breathFraction, "never below empty")
    }

    @Test
    fun Breath_RefillsAtTheRefillRate() {
        repeat(8) { SwimBreath.step(c, headUnder = true, dt = 1f) }
        assertEquals(0.2f, c.breathFraction, 1e-5f)
        assertEquals(0.7f, SwimBreath.step(c, headUnder = false, dt = 1f), 1e-5f, "5 s of breath per second")
        assertEquals(1f, SwimBreath.step(c, headUnder = false, dt = 1f), "up to full")
        SwimBreath.step(c, headUnder = true, dt = 5f)
        SwimBreath.refill(c)
        assertEquals(1f, c.breathFraction, "a respawn refills it")
    }

    @Test
    fun ZeroBreathSeconds_IsUnlimited() {
        val unlimited = SwimComponent(breathSeconds = 0f)
        repeat(100) { assertEquals(1f, SwimBreath.step(unlimited, headUnder = true, dt = 1f)) }
    }

    @Test
    fun Events_AtOnePercentSteps_AcrossTheWarning_AndAtEmptyOrFull() {
        assertFalse(SwimBreath.publishes(Float.NaN, 1f, 0.3f), "full at the start: nothing to say")
        assertFalse(SwimBreath.publishes(Float.NaN, 0.995f, 0.3f), "under 1 %")
        assertTrue(SwimBreath.publishes(Float.NaN, 0.99f, 0.3f))
        assertTrue(SwimBreath.publishes(0.5f, 0.49f, 0.3f))
        assertFalse(SwimBreath.publishes(0.5f, 0.495f, 0.3f))
        assertTrue(SwimBreath.publishes(0.302f, 0.299f, 0.3f), "crossing the warning down")
        assertTrue(SwimBreath.publishes(0.299f, 0.302f, 0.3f), "and up")
        assertTrue(SwimBreath.publishes(0.004f, 0f, 0.3f), "empty")
        assertTrue(SwimBreath.publishes(0.996f, 1f, 0.3f), "full again")
        assertFalse(SwimBreath.publishes(0f, 0f, 0.3f))
        assertTrue(SwimBreath.warns(c, 0.29f))
        assertFalse(SwimBreath.warns(c, 0.3f))
    }

    @Test
    fun AForcedBail_BailsWhateverThePolicy_Once() {
        val controller = PlayerController(waterResponse = WaterResponse.SWIM, respawnDelay = 1f)
        var bails = 0
        assertFalse(WaterRespawns.enter(controller) { bails++; 0f }, "swimmers do not bail on entering water")
        assertTrue(WaterRespawns.enter(controller, force = true) { bails++; 0f })
        assertFalse(WaterRespawns.enter(controller, force = true) { bails++; 0f }, "already bailing")
        assertEquals(1, bails)
    }
}
