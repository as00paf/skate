package com.pafoid.skate.engine.gameplay.skate.player

import com.pafoid.skate.engine.animation.ClipMark
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.skate.input.SkateIntent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A trick that has a clip of its own. */
class TrickClipTest {
    private val step = SkateStep()
    private val combo = ComboTracker(SkateComboComponent())
    private val skater = SkateStateComponent(animations = DEFAULT_SKATE_ANIMATIONS)
        .also { it.state = SkateState.RIDE }

    private fun frame(asked: SkateIntent, grounded: Boolean = true): CharacterMotion {
        skater.intent = asked
        return step.update(skater, combo, CharacterInput(grounded = grounded, horizontalSpeed = 3f), 1f / 60f) {}
    }

    @Test
    fun aFlipThatPops_PlaysItsClipThroughTheJump() {
        val popped = frame(SkateIntent(trick = TrickType.KICKFLIP))

        assertNotNull(popped.impulse)
        assertEquals("kickflip", popped.animation)
        assertEquals("kickflip", frame(SkateIntent.NONE, grounded = false).animation)
    }

    @Test
    fun aFlipAskedAfterThePop_PlaysItsOwnClipOrTheLateOne() {
        fun askedAfter(frames: Int): String? {
            skater.reset()
            skater.state = SkateState.RIDE
            frame(SkateIntent(olliePressed = true))
            repeat(frames) { frame(SkateIntent.NONE, grounded = false) }
            return frame(SkateIntent(airTrick = TrickType.KICKFLIP), grounded = false).animation
        }

        assertEquals("kickflip", askedAfter(1))
        assertEquals("late_kickflip", askedAfter(10))
        skater.animations = DEFAULT_SKATE_ANIMATIONS - "LATE_KICKFLIP"
        assertEquals("ollie", askedAfter(10))
    }

    @Test
    fun aShortOllie_IsNoBail() {
        frame(SkateIntent(olliePressed = true))
        skater.popMarks = FLIP

        assertFalse(skater.trickUnfinished)
    }

    /** The clip's time at each step until the ground, [flight] seconds after the pop. */
    private fun flight(flight: Float): List<Float> {
        var left = flight
        return generateSequence(0f) { time ->
            left -= DT
            if (left < -1e-4f) null else TrickClip.airborne(time, FLIP, left + DT, DT)
        }.toList()
    }

    @Test
    fun aLongJump_PlaysAsMadeUntilTheCatch_ThenStretchesToTheLanding() {
        val times = flight(1f)

        assertEquals(0.4f, times[24], 1e-3f)
        assertEquals(LAND, times.last(), 1e-3f)
        assertTrue(times.zipWithNext { a, b -> b - a }.max() < DT * 1.01f)
    }

    @Test
    fun aShortHopThatLandsAfterTheCatch_HurriesEvenlyFromTheFlick() {
        val steps = flight(0.55f)
        val speeds = steps.zipWithNext { a, b -> (b - a) / DT }

        assertEquals(LAND, steps.last(), 1e-3f)
        assertEquals(1f, speeds[2], 1e-3f)
        assertTrue(speeds.max() < 1.7f, "never faster than the rest of the flight needs: ${speeds.max()}")
    }

    @Test
    fun aHopThatLandsBeforeTheCatch_DoesNotPretendToCatch() {
        assertTrue(flight(0.4f).last() < CATCH)
    }

    @Test
    fun withoutAKnownLanding_TheClipWaitsAtItsLandMark() {
        assertEquals(LAND, TrickClip.airborne(LAND - 0.01f, FLIP, Float.NaN, DT))
    }

    @Test
    fun theLandingCountsFromTheClipsCatchMark() {
        frame(SkateIntent(trick = TrickType.KICKFLIP))
        skater.popMarks = FLIP

        skater.trickTime = CATCH - 0.01f
        assertTrue(skater.trickUnfinished)
        skater.trickTime = CATCH + 0.01f
        assertFalse(skater.trickUnfinished)
    }

    @Test
    fun crouching_GoesAsDeepAsHeld_AndStandsUpFasterThanAFifthOfASecond() {
        var time = Float.NaN
        repeat(30) { time = TrickClip.crouching(time, CROUCH, held = 0.5f, DT) }
        assertEquals(0.1f, time, 1e-3f)
        repeat(30) { time = TrickClip.crouching(time, CROUCH, held = 1f, DT) }
        assertEquals(0.2f, time, 1e-3f)

        val rising = generateSequence(time) { TrickClip.crouching(it, CROUCH, held = 0f, DT).takeUnless(Float::isNaN) }
        val up = rising.count() * DT
        assertTrue(up < 0.12f, "up in $up s")
    }

    private companion object {
        const val DT = 1f / 60f
        const val CATCH = 0.47f
        const val LAND = 0.79f
        val FLIP =
            listOf(ClipMark(0f, "pop"), ClipMark(0.13f, "flick"), ClipMark(CATCH, "catch"), ClipMark(LAND, "land"))
        val CROUCH = listOf(ClipMark(0.2f, "crouch"), ClipMark(0.29f, "snap"))
    }
}
