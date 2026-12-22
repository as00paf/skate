package com.pafoid.skate.engine.gameplay.ik

import com.pafoid.skate.engine.gameplay.ik.PushStride.Phase
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PushStrideTest {
    private val timing = PushStride.Timing(lift = 0.2f, plant = 0.55f, back = 0.8f)

    @Test
    fun Phase_FollowsTheCycle_AndWraps() {
        assertEquals(Phase.DECK, PushStride.phase(-1f, timing), "not pushing")
        assertEquals(Phase.LIFT, PushStride.phase(0.1f, timing))
        assertEquals(Phase.PLANTED, PushStride.phase(0.3f, timing))
        assertEquals(Phase.RETURN, PushStride.phase(0.7f, timing))
        assertEquals(Phase.DECK, PushStride.phase(0.9f, timing))
        assertEquals(Phase.PLANTED, PushStride.phase(1.3f, timing), "a looping state's time wraps")
    }

    @Test
    fun GroundBlend_LeavesTheDeck_StaysOnTheGround_AndComesBack() {
        assertEquals(0f, PushStride.groundBlend(-1f, timing))
        assertEquals(0f, PushStride.groundBlend(0f, timing))
        assertEquals(0.5f, PushStride.groundBlend(0.1f, timing), 1e-5f, "half way down at mid lift")
        assertEquals(1f, PushStride.groundBlend(0.2f, timing))
        assertEquals(1f, PushStride.groundBlend(0.5f, timing), "planted")
        assertEquals(0.5f, PushStride.groundBlend(0.675f, timing), 1e-5f, "half way back")
        assertEquals(0f, PushStride.groundBlend(0.8f, timing))
        assertEquals(0f, PushStride.groundBlend(0.95f, timing), "resting on the deck")
        var last = 0f
        for (k in 0..20) { val b = PushStride.groundBlend(0.2f * k / 20f, timing); assertTrue(b >= last - 1e-6f); last = b }
    }

    @Test
    fun StepHeight_ArcsOnlyWhileTheFootMoves() {
        assertEquals(0.06f, PushStride.stepHeight(0.1f, timing, 0.06f), 1e-5f, "top of the arc at mid lift")
        assertEquals(0f, PushStride.stepHeight(0.4f, timing, 0.06f), "flat while planted")
        assertEquals(0f, PushStride.stepHeight(0.9f, timing, 0.06f), "flat on the deck")
        assertTrue(PushStride.stepHeight(0.7f, timing, 0.06f) > 0f, "arcs on the way back")
    }

    @Test
    fun Cycle_ComesFromThePushStateOrGameplay() {
        assertEquals(0.4f, PushStride.cycle("push", 0.4f, "push"), 1e-6f)
        assertEquals(0.4f, PushStride.cycle("Push", 2.4f, "push"), 1e-5f, "case ignored, wrapped")
        assertEquals(-1f, PushStride.cycle("ride", 0.4f, "push"), "another state is no push")
        assertEquals(-1f, PushStride.cycle(null, 0.4f, "push"))
        assertEquals(-1f, PushStride.cycle("push", 0.4f, ""), "no push state configured")
        assertEquals(0.7f, PushStride.cycle("ride", 0.4f, "push", override = 0.7f), "gameplay's phase wins")
    }

    @Test
    fun PlantSide_IsTheRidersToeSide_OrTheLegsOwnSideWhenFacingAlongTheBoard() {
        val boardRight = Vector3f(1f, 0f, 0f)
        assertEquals(1f, PushStride.plantSide(Vector3f(1f, 0f, 0f), Vector3f(0f, 0f, -1f), boardRight, -1f), "facing +X")
        assertEquals(-1f, PushStride.plantSide(Vector3f(-1f, 0f, 0f), Vector3f(0f, 0f, 1f), boardRight, -1f), "facing -X")
        assertEquals(-1f, PushStride.plantSide(Vector3f(0f, 0f, 1f), Vector3f(1f, 0f, 0f), boardRight, -1f), "along: right leg goes right of the rider")
        assertEquals(1f, PushStride.plantSide(Vector3f(0f, 0f, 1f), Vector3f(1f, 0f, 0f), boardRight, 1f), "along: left leg")
    }

    @Test
    fun Hold_KeepsThePlantedSpot_UntilTheStrideIsTooLong() {
        val held = Vector3f(0f, 0f, 0f)
        PushStride.hold(held, Vector3f(0f, 0f, 0.3f), 0.5f)
        assertEquals(Vector3f(0f, 0f, 0f), held, "within reach: the foot does not move")
        PushStride.hold(held, Vector3f(0f, 0f, 0.8f), 0.5f)
        assertEquals(0.3f, held.z, 1e-5f, "dragged along at the stride limit")
    }

    @Test
    fun Shift_RestartsTheCycleWhenTheFootLeavesTheDeck() {
        assertEquals(0f, PushStride.shift(0.17f, 0.17f), 1e-6f)
        assertEquals(0.33f, PushStride.shift(0.5f, 0.17f), 1e-5f)
        assertEquals(0.93f, PushStride.shift(0.1f, 0.17f), 1e-5f, "before the start: the end of the last cycle")
        assertEquals(-1f, PushStride.shift(-1f, 0.17f), "not pushing stays not pushing")
    }
}
