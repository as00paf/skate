package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import org.joml.Vector2f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.sqrt

class LandingTest {
    private val dt = 1f / 60f
    private val step = LocomotionStep()
    private val c = LocomotionComponent().apply {
        animations = animations + (LandingMath.ROLL to "roll") + (LandingMath.HARD_LAND to "hard landing")
    }

    /** Falls for [frames] at [vy] m/s (down negative) moving at [vz] m/s along -Z, then touches down. */
    private fun fallThenLand(vy: Float, vz: Float, frames: Int = 30): CharacterMotion {
        val move = if (vz != 0f) Vector2f(0f, 1f) else Vector2f()
        repeat(frames) {
            step.update(c, CharacterInput(move = move, sprint = true, digitalMove = true, grounded = false,
                verticalSpeed = vy, horizontalVelocity = Vector2f(0f, -vz)), dt)
        }
        return step.update(c, CharacterInput(move = move, sprint = true, digitalMove = true, grounded = true,
            horizontalVelocity = Vector2f(0f, -vz)), dt)
    }

    private fun speedFrom(height: Float) = -sqrt(2f * STANDARD_GRAVITY * height)

    @Test
    fun Landing_FromAHighFallWhileRunning_Rolls_AndKeepsMostOfTheSpeed() {
        val m = fallThenLand(speedFrom(3f), 8f)
        assertEquals(Landing.ROLL, c.landing)
        assertEquals("ROLL", m.state)
        assertEquals("roll", m.animation)
        assertTrue(m.crouch, "rolls low")
        assertTrue(m.velocity.length() >= 0.8f * 8f * c.landingTuning.rollSpeedKeep,
            "keeps going: ${m.horizontalVelocity}")
        assertTrue(m.velocity.z < 0f, "along the fall's heading")
        var frames = 1
        while (c.landing != Landing.NONE && frames < 300) { step.update(c, CharacterInput(move = Vector2f(0f, 1f),
            sprint = true, digitalMove = true), dt); frames++ }
        assertEquals(c.landingTuning.rollTime / dt, frames.toFloat(), 2f,
            "the roll lasts its time, then running resumes")
    }

    @Test
    fun Landing_AfterARoll_HeRunsOnWithoutAFrameOfCrouch() {
        fallThenLand(speedFrom(3f), 8f)
        val input = CharacterInput(move = Vector2f(0f, 1f), sprint = true, digitalMove = true, crouched = true)
        var m = step.update(c, input, dt)
        while (m.state == "ROLL") m = step.update(c, input, dt)
        assertEquals("RUN", m.state, "the body is still low for this frame")
        assertEquals("CROUCH_WALK", step.update(c, input, dt).state, "it stays low: something is over it")
    }

    @Test
    fun Landing_FromAHighFallStandingStill_IsHard_AndHoldsStill() {
        val m = fallThenLand(speedFrom(3f), 0f)
        assertEquals(Landing.HARD, c.landing)
        assertEquals("HARD_LAND", m.state)
        assertEquals(0f, m.velocity.length(), 1e-5f)
        val pushed = step.update(c, CharacterInput(move = Vector2f(0f, 1f), digitalMove = true), dt)
        assertEquals(0f, pushed.velocity.length(), 1e-5f, "the stick does nothing yet")
    }

    @Test
    fun Landing_FromALowFall_IsANormalLanding() {
        val m = fallThenLand(speedFrom(1.2f), 8f)
        assertEquals(Landing.NONE, c.landing)
        assertEquals("RUN", m.state)
    }

    @Test
    fun LandingMath_FallHeight_IsTheDropThatReachesTheSpeed() {
        assertEquals(3f, LandingMath.fallHeight(-speedFrom(3f), STANDARD_GRAVITY), 1e-4f)
        assertEquals(Landing.ROLL, LandingMath.on(-speedFrom(2.6f), STANDARD_GRAVITY, 5f, LandingTuning()))
        assertEquals(Landing.HARD, LandingMath.on(-speedFrom(2.6f), STANDARD_GRAVITY, 0.5f, LandingTuning()))
        assertEquals(Landing.NONE, LandingMath.on(-speedFrom(2.4f), STANDARD_GRAVITY, 5f, LandingTuning()))
    }

    @Test
    fun Balance_OnANarrowGround_CapsTheSpeed_AndNamesTheState() {
        c.animations = c.animations + (PostureMath.BALANCE to "balance")
        var m = step.update(c, CharacterInput(move = Vector2f(0f, 1f), sprint = true, digitalMove = true,
            groundWidth = 0.3f), dt)
        repeat(60) { m = step.update(c, CharacterInput(move = Vector2f(0f, 1f), sprint = true, digitalMove = true,
            groundWidth = 0.3f), dt) }
        assertTrue(c.balancing)
        assertEquals("BALANCE", m.state)
        assertEquals(c.postureTuning.balanceSpeed, m.velocity.length(), 1e-3f)
        m = step.update(c, CharacterInput(move = Vector2f(0f, 1f), sprint = true, digitalMove = true,
            groundWidth = 0.8f), dt)
        assertEquals("RUN", m.state, "wider than the max: off the beam")
    }

    @Test
    fun Balance_GoesOnThroughAHop_AndEndsInAFall() {
        fun walk(grounded: Boolean, width: Float) = step.update(
            c,
            CharacterInput(move = Vector2f(0f, 1f), digitalMove = true, grounded = grounded, groundWidth = width),
            dt,
        )
        repeat(30) { walk(grounded = true, width = 0.3f) }
        repeat(3) { assertEquals("BALANCE", walk(grounded = false, width = Float.NaN).state, "hop, frame $it") }
        repeat(30) { walk(grounded = false, width = Float.NaN) }
        assertEquals("AIR", walk(grounded = false, width = Float.NaN).state)
        walk(grounded = true, width = Float.NaN)
        assertTrue(!c.balancing, "on wide ground again")
    }
}

private val CharacterMotion.velocity get() = requireNotNull(horizontalVelocity) { "no horizontal velocity" }
