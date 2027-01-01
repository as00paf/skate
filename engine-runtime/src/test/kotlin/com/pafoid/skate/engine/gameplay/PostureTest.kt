package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import org.joml.Vector2f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PostureTest {
    private val dt = 1f / 60f
    private val step = LocomotionStep()
    private val c = LocomotionComponent()

    private fun input(crouch: Boolean = false, sprint: Boolean = true, overhead: Float = Float.NaN,
        crouched: Boolean = false) =
        CharacterInput(
            move = Vector2f(0f, 1f), digitalMove = true, sprint = sprint, crouch = crouch, crouched = crouched,
            overheadClearance = overhead,
        )

    private fun runUp(frames: Int = 60) = repeat(frames) { step.update(c, input(), dt) }

    @Test
    fun Crouch_HeldCrouchesTheBody_AndWalksSlower() {
        var m = step.update(c, input(sprint = false, crouch = true), dt)
        repeat(60) { m = step.update(c, input(sprint = false, crouch = true), dt) }
        assertEquals(Posture.CROUCH, c.posture)
        assertTrue(m.crouch, "asks the body to crouch")
        assertEquals(c.walkSpeed * c.crouchSpeedScale, m.velocity.length(), 1e-3f)
        val up = step.update(c, input(sprint = false), dt)
        assertEquals(Posture.STAND, c.posture)
        assertFalse(up.crouch, "let go: stands up")
    }

    @Test
    fun Crouch_LetGo_AsksToStand_ButMovesCrouchedWhileACeilingKeepsTheBodyDown() {
        repeat(60) { step.update(c, input(sprint = false, crouch = true, crouched = true), dt) }
        val m = step.update(c, input(sprint = false, crouched = true), dt)
        assertEquals(Posture.STAND, c.posture)
        assertFalse(m.crouch, "asks the body to stand: it does once there is room")
        assertEquals(c.walkSpeed * c.crouchSpeedScale, m.velocity.length(), 1e-3f,
            "still down: the crouched speed")
    }

    @Test
    fun Slide_CrouchPressedAtRunSpeed_BoostsThenBrakes_AndEndsCrouchedOrStanding() {
        runUp()
        assertEquals(c.runSpeed, c.speed, 1e-3f)
        val start = step.update(c, input(crouch = true), dt)
        assertEquals(Posture.SLIDE, c.posture)
        assertTrue(start.crouch)
        assertTrue(start.velocity.length() > c.runSpeed,
            "the slide starts faster than the run: ${start.horizontalVelocity}")
        var last = start.velocity.length()
        var frames = 0
        while (c.posture == Posture.SLIDE && frames < 600) {
            val m = step.update(c, input(crouch = true), dt)
            if (c.posture == Posture.SLIDE) {
                assertTrue(m.velocity.length() <= last + 1e-4f, "brakes")
                last = m.velocity.length()
            }
            frames++
        }
        assertEquals(c.postureTuning.slideMaxTime / dt, frames.toFloat(), 2f, "ends at the slide's max time")
        assertEquals(Posture.CROUCH, c.posture, "crouch still held: crouches")
    }

    @Test
    fun Slide_CrouchTappedInTheAir_SlidesOnLanding_UnlessTooEarly() {
        fun landsAfter(seconds: Float): Posture {
            c.reset()
            runUp()
            val air = input().copy(grounded = false, horizontalVelocity = Vector2f(0f, c.runSpeed))
            step.update(c, air.copy(crouch = true), dt)
            repeat((seconds / dt).toInt()) { step.update(c, air, dt) }
            step.update(c, input(), dt)
            return c.posture
        }
        assertEquals(Posture.SLIDE, landsAfter(c.postureTuning.slideBufferTime * 0.7f))
        assertEquals(Posture.STAND, landsAfter(c.postureTuning.slideBufferTime * 2f))
    }

    @Test
    fun Slide_NotFromAWalk_NorWhenCrouchWasAlreadyHeld() {
        repeat(60) { step.update(c, input(sprint = false), dt) }
        step.update(c, input(sprint = false, crouch = true), dt)
        assertEquals(Posture.CROUCH, c.posture, "walking: crouches")

        val held = LocomotionComponent()
        repeat(60) { step.update(held, input(crouch = true), dt) }
        assertEquals(Posture.CROUCH, held.posture, "crouch held from the start: a crouch-run, no slide")
    }

    @Test
    fun Slide_StickBendsItOnlyAtTheSteerRate() {
        runUp()
        step.update(c, input(crouch = true), dt)
        val before = Vector3f(c.heading)
        step.update(c, input(crouch = true).copy(move = Vector2f(1f, 0f)), dt)
        val turned = before.angle(c.heading)
        assertEquals(c.postureTuning.slideSteer * dt, turned, 1e-4f)
    }

    @Test
    fun Slide_EndsUnderALowCeilingAsACrawl() {
        runUp()
        step.update(c, input(crouch = true), dt)
        var m = step.update(c, input(overhead = 1f), dt)
        repeat(200) { m = step.update(c, input(overhead = 1f), dt) }
        assertEquals(Posture.CRAWL, c.posture)
        assertEquals(c.runSpeed * c.postureTuning.crawlSpeedScale, m.velocity.length(), 0.05f)
    }

    @Test
    fun Crawl_CrouchedUnderACeilingLowerThanTheClearance() {
        step.update(c, input(sprint = false, crouch = true, overhead = 1.2f), dt)
        assertEquals(Posture.CRAWL, c.posture)
        step.update(c, input(sprint = false, crouch = true, overhead = 1.5f), dt)
        assertEquals(Posture.CROUCH, c.posture, "room enough: a crouch")
    }

    @Test
    fun Posture_StandsInTheAir_AndJumpLeavesTheSlide() {
        runUp()
        step.update(c, input(crouch = true), dt)
        step.update(c, CharacterInput(move = Vector2f(0f, 1f), digitalMove = true, sprint = true, crouch = true,
            jumpPressed = true), dt)
        assertEquals(LocomotionState.TAKEOFF, c.state)
        assertEquals(Posture.STAND, c.posture)
    }

    @Test
    fun Posture_StateNameUsesThePostureClipOnlyWhenTheMapHasIt() {
        c.animations = c.animations - setOf(PostureMath.CROUCH_IDLE, PostureMath.CROUCH_WALK)
        step.update(c, input(sprint = false, crouch = true), dt)
        assertEquals("WALK", step.update(c, input(sprint = false, crouch = true), dt).state, "no crouch clip: the walk")
        c.animations = c.animations + (PostureMath.CROUCH_WALK to "crouch walk")
        val m = step.update(c, input(sprint = false, crouch = true), dt)
        assertEquals(PostureMath.CROUCH_WALK, m.state)
        assertEquals("crouch walk", m.animation)
    }

    @Test
    fun PostureMath_Steer_TurnsAtMostTheGivenAngle() {
        val heading = Vector3f(0f, 0f, 1f)
        PostureMath.steer(heading, Vector3f(1f, 0f, 0f), 0.1f)
        assertEquals(0.1f, MotionMath.yawOfDirection(heading), 1e-5f)
        PostureMath.steer(heading, Vector3f(0f, 0f, 1f), 1f)
        assertEquals(0f, MotionMath.yawOfDirection(heading), 1e-5f, "within reach: exactly onto it")
    }
}

private val CharacterMotion.velocity get() = requireNotNull(horizontalVelocity) { "no horizontal velocity" }
