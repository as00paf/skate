package com.pafoid.skate.engine.gameplay.skate.player

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TrickFeetTest {
    private val tuning = TrickTuning(flipFootLift = 0.2f, shoveItFootLift = 0.1f, flipFlick = 0.15f)

    @Test
    fun Lift_FeetRiseOffTheDeck_HoldMidTrick_AndComeDownToCatchIt() {
        for (trick in listOf(TrickType.KICKFLIP, TrickType.HEELFLIP)) {
            assertEquals(0f, TrickFeet.lift(trick, 0f, tuning), "$trick: on the deck at the pop")
            assertEquals(0.2f, TrickFeet.lift(trick, 0.5f, tuning), 1e-6f, "$trick: up mid-flip")
            assertEquals(0f, TrickFeet.lift(trick, 1f, tuning), 1e-6f, "$trick: caught")
            assertEquals(0f, TrickFeet.lift(trick, 1.4f, tuning), 1e-6f, "$trick: past the catch")
        }
        assertEquals(0.1f, TrickFeet.lift(TrickType.SHOVE_IT, 0.5f, tuning), 1e-6f, "a shove-it lifts less")
        assertEquals(0.1f, TrickFeet.lift(TrickType.THREE_SIXTY_SHOVE_IT, 0.5f, tuning), 1e-6f)
        assertEquals(0f, TrickFeet.lift(TrickType.OLLIE, 0.5f, tuning), "an ollie: the deck lock and the clip")
        assertEquals(0f, TrickFeet.lift(null, 0.5f, tuning), "no trick")
    }

    @Test
    fun Lift_RisesAndFallsSmoothly() {
        var last = 0f
        for (k in 0..10) {
            val l = TrickFeet.lift(TrickType.KICKFLIP, TrickFeet.RISE_END * k / 10f, tuning)
            assertTrue(l >= last - 1e-6f, "rising at $k: $l")
            last = l
        }
        for (k in 0..10) {
            val progress = TrickFeet.CATCH_START + (1f - TrickFeet.CATCH_START) * k / 10f
            val l = TrickFeet.lift(TrickType.KICKFLIP, progress, tuning)
            assertTrue(l <= last + 1e-6f, "coming down at $k: $l")
            last = l
        }
    }

    @Test
    fun FrontFlick_KickflipToTheToes_HeelflipToTheHeels_OnlyEarlyInTheFlip() {
        assertEquals(0.15f, TrickFeet.frontFlick(TrickType.KICKFLIP, TrickFeet.FLICK_END / 2f, tuning), 1e-5f)
        assertEquals(-0.15f, TrickFeet.frontFlick(TrickType.HEELFLIP, TrickFeet.FLICK_END / 2f, tuning), 1e-5f)
        assertEquals(0f, TrickFeet.frontFlick(TrickType.KICKFLIP, 0f, tuning), 1e-6f, "starts on the deck")
        assertEquals(0f, TrickFeet.frontFlick(TrickType.KICKFLIP, TrickFeet.FLICK_END, tuning), 1e-6f, "back over")
        assertEquals(0f, TrickFeet.frontFlick(TrickType.KICKFLIP, 0.8f, tuning), "no flick at the catch")
        assertEquals(0f, TrickFeet.frontFlick(TrickType.SHOVE_IT, 0.25f, tuning), "a shove-it does not flick")
        assertEquals(0f, TrickFeet.frontFlick(TrickType.OLLIE, 0.25f, tuning))
    }
}
