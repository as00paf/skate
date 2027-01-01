package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.locomotionOf
import com.pafoid.skate.engine.gameplay.ground.GroundConfig
import com.pafoid.skate.testing.orFail
import org.joml.Vector2f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.sqrt

class LocomotionStepTest {
    private val dt = 0.016f
    private val step = LocomotionStep()
    private val c = LocomotionComponent()

    private fun stick(x: Float, y: Float, grounded: Boolean = true, jump: Boolean = false, sprint: Boolean = false) =
        CharacterInput(move = Vector2f(x, y), grounded = grounded, jumpPressed = jump, sprint = sprint)

    @Test
    fun Locomotion_StandingStill_BrakesAPushOnlyOnAFrictionlessBodyOnTheGround() {
        val pushed = CharacterInput(horizontalVelocity = Vector2f(0.6f, -0.8f), frictionless = true)
        val braked = step.update(c, pushed, 0.02f).horizontalVelocity
        assertEquals(1f - c.deceleration * 0.02f, braked?.length() ?: 0f, 1e-4f)
        assertTrue(braked != null && braked.x > 0f && braked.z < 0f, "keeps its direction: $braked")
        assertEquals(0f, step.update(c, pushed, 1f).horizontalVelocity?.length())
        assertNull(step.update(c, pushed.copy(frictionless = false), dt).horizontalVelocity)
        assertNull(step.update(c, pushed.copy(grounded = false), dt).horizontalVelocity)
    }

    @Test
    fun Locomotion_StickBelowDeadZoneStaysIdle() {
        val m = step.update(c, stick(0.1f, 0.05f), dt)
        assertEquals("IDLE", m.state)
        assertNull(m.horizontalVelocity)
        assertEquals(LocomotionState.IDLE, c.state)
    }

    @Test
    fun Locomotion_GamepadStickWalksTowardCameraRelativeDirection() {
        var m = step.update(c, stick(0f, 0.4f), dt)
        repeat(30) { m = step.update(c, stick(0f, 0.4f), dt) }
        assertEquals("WALK", m.state)
        val v = m.horizontalVelocity.orFail()
        assertTrue(v.z < 0f)
        val expected = c.walkSpeed * 0.4f / c.runInputThreshold
        assertEquals(expected, v.length(), 1e-3f)
        assertEquals("walking", m.animation)
        assertEquals(expected, c.speed, 1e-3f, "the speed is kept on the component")
    }

    @Test
    fun Locomotion_SlightStickWalksSlowlyAndPlaysTheWalkClipAtMatchingRate() {
        var m = step.update(c, stick(0f, 0.16f), dt)
        repeat(60) { m = step.update(c, stick(0f, 0.16f), dt) }
        assertEquals("WALK", m.state)
        assertEquals("walking", m.animation)
        assertEquals(c.walkSpeed * LocomotionMath.MIN_WALK_SHARE, c.speed, 1e-3f)
        assertEquals(LocomotionMath.MIN_WALK_SHARE, m.animationRate, 1e-3f)
        assertTrue(m.animationRate > 0f, "the walk never freezes while the body moves")
    }

    @Test
    fun Locomotion_AnimationRateFollowsActualSpeed() {
        assertEquals(1f, LocomotionMath.animationRate(LocomotionState.WALK, c.walkSpeed, c), 1e-4f)
        assertEquals(0.6f, LocomotionMath.animationRate(LocomotionState.WALK, c.walkSpeed * 0.6f, c), 1e-4f)
        assertEquals(1f, LocomotionMath.animationRate(LocomotionState.RUN, c.runSpeed, c), 1e-4f)
        assertEquals(1f, LocomotionMath.animationRate(LocomotionState.IDLE, 0f, c), 1e-4f)
    }

    @Test
    fun Locomotion_KeysWalkAtFullSpeed() {
        val keys = CharacterInput(move = Vector2f(0f, 0.3f), grounded = true, digitalMove = true)
        repeat(60) { step.update(c, keys, dt) }
        assertEquals(c.walkSpeed, c.speed, 1e-3f)
    }

    @Test
    fun Locomotion_FullStickOrSprintRuns() {
        assertEquals("RUN", step.update(c, stick(0f, 1f), dt).state)
        assertEquals("RUN", step.update(LocomotionComponent(), stick(0f, 0.3f, sprint = true), dt).state)
    }

    @Test
    fun Jump_TakesOffOnTheNextFrame_AtTheSpeedThatReachesJumpHeight_Once() {
        assertEquals("TAKEOFF", step.update(c, stick(0f, 0f, jump = true), dt).state)
        val launch = step.update(c, stick(0f, 0f), dt)
        assertEquals(LocomotionState.AIR, c.state)
        assertEquals(sqrt(2f * STANDARD_GRAVITY * c.jumpHeight), launch.verticalVelocity, 1e-4f)
        assertNull(launch.impulse, "a set speed, not an impulse: the same height whatever the mass")
        repeat(30) { assertTrue(step.update(c, stick(0f, 0f, grounded = false), dt).verticalVelocity.isNaN(), "launched once") }
    }

    @Test
    fun PushOff_ShowsFromThePress_ThenHeFalls() {
        val press = step.update(c, stick(0f, 0f, jump = true), dt)
        assertEquals(c.pushOffTuning.clipStart, press.animationTime, 1e-4f, "past the wind-up of the clip")
        var shown = 0
        while (step.update(c, stick(0f, 0f, grounded = shown < 2), dt).state == "TAKEOFF") shown++
        assertEquals(c.pushOffTuning.time, shown * dt, dt)
        assertEquals("AIR", step.update(c, stick(0f, 0f, grounded = false), dt).state)
    }

    @Test
    fun PushOff_OutOfARun_PlaysTheClipOfTheLeadingKnee_WhenThereIsOne() {
        c.animations = c.animations + (PushOff.RUN_RIGHT_KNEE to "leap")
        fun jumpAt(speed: Float): CharacterMotion {
            c.reset()
            repeat(60) { step.update(c, stick(0f, 0.4f, sprint = speed > c.walkSpeed), dt) }
            return step.update(c, stick(0f, 0.4f, jump = true).copy(leftKneeLeads = false), dt)
        }
        assertEquals("leap", jumpAt(c.runSpeed).animation)
        assertEquals("jump", jumpAt(c.walkSpeed).animation)
    }

    @Test
    fun PushOff_TheKneeOnItsWayForwardLeads() {
        fun leads(left: Vector3f, right: Vector3f) = PushOff.leftKneeLeads(left, right)
        assertTrue(leads(Vector3f(0.1f, 0.27f, 0.4f), Vector3f(-0.1f, 0.06f, -0.42f)), "in front")
        assertTrue(leads(Vector3f(0.1f, 0.39f, -0.2f), Vector3f(-0.1f, 0.07f, 0.09f)), "swinging past the right foot")
        assertFalse(leads(Vector3f(0.1f, 0.06f, 0.02f), Vector3f(-0.1f, 0.26f, -0.04f)), "on the ground")
    }

    @Test
    fun Interrupted_ByAClimbOrASwim_TheFallBeforeIsForgotten() {
        c.animations = c.animations + (LandingMath.ROLL to "roll")
        step.update(c, stick(0f, 1f, jump = true), dt)
        repeat(60) { step.update(c, stick(0f, 1f, grounded = false).copy(verticalSpeed = -9f), dt) }
        step.interrupt(c)
        val onTop = CharacterInput(move = Vector2f(0f, 1f), horizontalVelocity = Vector2f(0f, -5f))
        assertEquals("RUN", step.update(c, onTop, dt).state, "neither a roll nor a falling pose")
    }

    @Test
    fun Jump_WindUp_DelaysTheTakeOffByTakeOffTime() {
        c.takeOffTime = 0.1f
        step.update(c, stick(0f, 0f, jump = true), dt)
        var t = 0f
        var launchedAt = Float.NaN
        while (t < 0.3f && launchedAt.isNaN()) {
            t += dt
            if (!step.update(c, stick(0f, 0f), dt).verticalVelocity.isNaN()) launchedAt = t
        }
        assertEquals(0.1f, launchedAt, dt + 1e-4f)
    }

    /** On flat ground with simple gravity, the button held for [holdFor] s. */
    private fun apex(holdFor: Float, gravity: Float = STANDARD_GRAVITY): Float {
        var y = 0f
        var vy = 0f
        var top = 0f
        var t = 0f
        var pressed = true
        repeat(240) {
            val grounded = y <= 0f && vy <= 0f
            val m = step.update(c, CharacterInput(grounded = grounded, jumpPressed = pressed, jumpHeld = t < holdFor, verticalSpeed = vy, gravity = gravity), dt)
            pressed = false
            if (!m.verticalVelocity.isNaN()) vy = m.verticalVelocity
            if (!grounded || vy > 0f) {
                vy -= gravity * dt
                y = (y + vy * dt).coerceAtLeast(0f)
            }
            top = maxOf(top, y)
            t += dt
        }
        return top
    }

    @Test
    fun JumpArc_AHeldJumpPeaksAtJumpHeight_WhateverTheGravity() {
        assertEquals(c.jumpHeight, apex(holdFor = 10f), 0.05f)
        c.jumpHeight = 1.6f
        assertEquals(1.6f, apex(holdFor = 10f, gravity = 20f), 0.08f)
        assertEquals(LocomotionState.IDLE, c.state, "lands")
    }

    @Test
    fun JumpArc_ReleasingEarly_CutsTheRiseToJumpReleaseScale() {
        val full = apex(holdFor = 10f)
        c.reset()
        val tap = apex(holdFor = 0.05f)
        assertTrue(tap < full * 0.6f, "a tap jumps lower: $tap vs $full")
        c.reset()
        c.jumpReleaseScale = 1f
        assertEquals(full, apex(holdFor = 0.05f), 1e-3f, "scale 1: every jump is the full height")
    }

    @Test
    fun CoyoteTime_AJumpJustAfterWalkingOffAnEdgeStillTakesOff() {
        repeat(3) { step.update(c, stick(0f, 1f), dt) }
        step.update(c, stick(0f, 1f, grounded = false), c.coyoteTime / 2f)
        assertEquals(LocomotionState.RUN, c.state, "inside the coyote time")
        assertEquals("TAKEOFF", step.update(c, stick(0f, 1f, grounded = false, jump = true), dt).state)
        assertFalse(step.update(c, stick(0f, 1f, grounded = false), dt).verticalVelocity.isNaN(), "it leaves with the jump's speed")
    }

    @Test
    fun CoyoteTime_OnceOver_AJumpInTheAirDoesNothing() {
        step.update(c, stick(0f, 0f, grounded = false), c.coyoteTime + 0.01f)
        assertEquals(LocomotionState.AIR, c.state)
        val m = step.update(c, stick(0f, 0f, grounded = false, jump = true), dt)
        assertEquals("AIR", m.state)
        assertTrue(m.verticalVelocity.isNaN())
    }

    @Test
    fun JumpBuffer_APressJustBeforeLanding_JumpsOnLanding() {
        repeat(2) { step.update(c, stick(0f, 0f, grounded = false), 0.5f) }
        step.update(c, stick(0f, 0f, grounded = false, jump = true), dt)
        repeat(5) { step.update(c, stick(0f, 0f, grounded = false), dt) }
        assertEquals("IDLE", step.update(c, stick(0f, 0f), dt).state, "lands")
        assertEquals("TAKEOFF", step.update(c, stick(0f, 0f), dt).state, "the buffered press jumps")
        assertFalse(step.update(c, stick(0f, 0f), dt).verticalVelocity.isNaN())
        repeat(3) { step.update(c, stick(0f, 0f, grounded = false), dt) }
        assertEquals(0f, c.jumpBuffer, "the press is used once")
    }

    @Test
    fun JumpBuffer_APressTooLongBeforeLanding_IsDropped() {
        step.update(c, stick(0f, 0f, grounded = false), 0.5f)
        step.update(c, stick(0f, 0f, grounded = false, jump = true), dt)
        step.update(c, stick(0f, 0f, grounded = false), c.jumpBufferTime + 0.05f)
        step.update(c, stick(0f, 0f), dt)
        assertEquals("IDLE", step.update(c, stick(0f, 0f), dt).state)
    }

    @Test
    fun Momentum_ReleasingTheStickBrakesWithWeight_InsteadOfStoppingDead() {
        repeat(60) { step.update(c, stick(0f, -1f, sprint = true), dt) }
        assertEquals(c.runSpeed, c.speed, 1e-3f)
        val first = step.update(c, stick(0f, 0f), dt)
        assertTrue(first.horizontalVelocity.orFail().length() > c.runSpeed * 0.8f, "still carrying the run")
        var frames = 0
        while (c.speed > 0f && frames < 200) {
            step.update(c, stick(0f, 0f), dt)
            frames++
        }
        val stopTime = frames * dt
        assertTrue(stopTime in 0.1f..0.6f, "stops in a quick but not instant $stopTime s")
    }

    @Test
    fun Momentum_StartsFasterThanItStops() {
        assertTrue(c.acceleration > c.deceleration)
        assertTrue(LocomotionMath.groundRate(7f, 0f, c) == c.deceleration)
        assertTrue(LocomotionMath.groundRate(0f, 7f, c) == c.acceleration)
    }

    @Test
    fun AirControl_BendsTheFlight_KeepsTheRunUpSpeed_AndCannotSnapBack() {
        step.update(c, stick(0f, 0f, grounded = false), 0.5f)
        val running = Vector2f(0f, -c.runSpeed)
        val forward = step.update(c, CharacterInput(move = Vector2f(0f, 1f), digitalMove = true, grounded = false, horizontalVelocity = running), dt)
        val forwardSpeed = forward.horizontalVelocity.orFail().length()
        assertEquals(c.runSpeed, forwardSpeed, 1e-3f, "keys without sprint keep the run-up's speed in the air")
        val back = step.update(c, CharacterInput(move = Vector2f(0f, -1f), grounded = false, horizontalVelocity = running), dt)
        val v = back.horizontalVelocity.orFail()
        assertTrue(v.z < -c.runSpeed + c.acceleration * c.airControl * dt + 1e-3f, "one frame of stick back only slows it a little: $v")
        assertTrue(v.z < 0f, "still flying forward")
    }

    @Test
    fun Locomotion_CoyoteTimeKeepsTheCharacterGroundedBriefly() {
        step.update(c, stick(0f, 0f, grounded = false), c.coyoteTime / 2f)
        assertEquals(LocomotionState.IDLE, c.state, "inside coyote time")
        step.update(c, stick(0f, 0f, grounded = false), c.coyoteTime)
        assertEquals(LocomotionState.AIR, c.state)
    }

    @Test
    fun Locomotion_LandingRequiresMinAirTime_AfterAJumpOnly() {
        step.update(c, stick(0f, 0f, grounded = false), 0.2f)
        assertEquals(LocomotionState.AIR, c.state)
        assertEquals("IDLE", step.update(c, stick(0f, 0f), 0.01f).state, "a small drop lands at once")
        step.update(c, stick(0f, 0f, jump = true), dt)
        step.update(c, stick(0f, 0f), dt)
        step.update(c, stick(0f, 0f), dt)
        assertEquals(LocomotionState.AIR, c.state, "the ground probe still sees the ground he left")
        step.update(c, stick(0f, 0f), 0.2f)
        assertEquals(LocomotionState.IDLE, c.state)
    }

    @Test
    fun Locomotion_StateLivesInTheComponent_SoTwoComponentsDoNotShareIt() {
        val other = LocomotionComponent()
        step.update(c, stick(0f, 1f), dt)
        step.update(other, stick(0f, 0f), dt)
        assertEquals(LocomotionState.RUN, c.state)
        assertEquals(LocomotionState.IDLE, other.state)
        step.update(c, stick(0f, 1f), dt)
        assertEquals(dt, c.stateTime, 1e-5f, "RUN was entered on the first frame (time reset), then one more frame")
    }

    @Test
    fun Locomotion_TurnsAtTheComponentsRotationSpeed() {
        c.rotationSpeed = 4f
        val m = step.update(c, stick(1f, 0f), dt)
        assertEquals(4f, m.yawRate)
        assertFalse(m.targetYaw.isNaN())
    }

    @Test
    fun Locomotion_RespawnStandsStill() {
        repeat(5) { step.update(c, stick(0f, 1f), dt) }
        step.respawn(c)
        assertEquals(LocomotionState.IDLE, c.state)
        assertEquals(0f, c.speed)
    }

    @Test
    fun Locomotion_AnAim_FacesTheBodyAtOnce_MovingOrNot() {
        val idle = step.update(c, CharacterInput(faceYaw = 1.2f), dt)
        assertEquals("IDLE", idle.state)
        assertEquals(1.2f, idle.targetYaw, 1e-6f)
        assertTrue(idle.snapYaw)
        val strafe = step.update(c, CharacterInput(move = Vector2f(1f, 0f), faceYaw = -0.4f), dt)
        assertEquals(-0.4f, strafe.targetYaw, 1e-6f, "strafing keeps facing the aim")
        assertTrue(strafe.snapYaw)
        val free = step.update(LocomotionComponent(), stick(1f, 0f), dt)
        assertFalse(free.snapYaw, "no aim: the body turns toward the move")
    }
}

class LocomotionMathTest {
    private val c = LocomotionComponent()

    @Test
    fun TargetSpeed_PerState_AndAirKeepsWhatIsAskedFor() {
        assertEquals(0f, LocomotionMath.targetSpeed(LocomotionState.IDLE, 1f, false, c))
        assertEquals(c.walkSpeed, LocomotionMath.targetSpeed(LocomotionState.WALK, 0.65f, false, c))
        assertEquals(c.runSpeed, LocomotionMath.targetSpeed(LocomotionState.RUN, 0.3f, false, c))
        assertEquals(c.walkSpeed, LocomotionMath.targetSpeed(LocomotionState.AIR, 0.3f, false, c))
        assertEquals(c.runSpeed, LocomotionMath.targetSpeed(LocomotionState.AIR, 0.3f, true, c))
        assertEquals(c.runSpeed, LocomotionMath.targetSpeed(LocomotionState.TAKEOFF, 0.9f, false, c))
    }

    @Test
    fun Acceleration_IsScaledByAirControlInTheAir() {
        assertEquals(c.acceleration, LocomotionMath.acceleration(true, c))
        assertEquals(c.acceleration * c.airControl, LocomotionMath.acceleration(false, c), 1e-5f)
    }

    @Test
    fun Input_DeadZoneAndRunThreshold() {
        assertFalse(LocomotionMath.hasInput(c.moveDeadZone, c))
        assertTrue(LocomotionMath.hasInput(c.moveDeadZone + 0.01f, c))
        assertFalse(LocomotionMath.wantsRun(0.5f, false, c))
        assertTrue(LocomotionMath.wantsRun(0.5f, true, c))
        assertTrue(LocomotionMath.wantsRun(c.runInputThreshold + 0.01f, false, c))
        assertFalse(LocomotionMath.wantsRun(0.1f, true, c), "sprint alone does not run inside the dead zone")
        assertEquals(0f, LocomotionMath.moveMagnitude(CharacterInput(move = Vector2f(Float.NaN, 0f))))
    }

    @Test
    fun Input_KeysWalk_OnlySprintRuns() {
        assertFalse(LocomotionMath.wantsRun(1f, false, c, digital = true))
        assertTrue(LocomotionMath.wantsRun(1f, true, c, digital = true))
        assertEquals(c.walkSpeed, LocomotionMath.targetSpeed(LocomotionState.AIR, 1f, false, c, digital = true))
        assertEquals(c.runSpeed, LocomotionMath.targetSpeed(LocomotionState.AIR, 1f, true, c, digital = true))
    }

    @Test
    fun AirTime_AndLaunchOnlyAtTakeOffEnd() {
        assertEquals(0f, LocomotionMath.airborneTime(1f, true, 0.1f))
        assertEquals(1.1f, LocomotionMath.airborneTime(1f, false, 0.1f), 1e-5f)
        assertTrue(LocomotionMath.launches(true, LocomotionState.TAKEOFF, LocomotionState.AIR))
        assertFalse(LocomotionMath.launches(true, LocomotionState.WALK, LocomotionState.AIR))
        assertFalse(LocomotionMath.launches(false, LocomotionState.TAKEOFF, LocomotionState.AIR))
    }

    @Test
    fun JumpSpeed_ReachesTheHeight() {
        val v = LocomotionMath.jumpSpeed(1.2f, 9.81f)
        assertEquals(1.2f, v * v / (2f * 9.81f), 1e-4f)
        assertEquals(0f, LocomotionMath.jumpSpeed(-1f, 9.81f))
    }

    @Test
    fun CanJump_OnTheGround_OrWithinCoyoteTime() {
        assertTrue(LocomotionMath.canJump(true, 5f, c))
        assertTrue(LocomotionMath.canJump(false, c.coyoteTime, c))
        assertFalse(LocomotionMath.canJump(false, c.coyoteTime + 0.01f, c))
    }

    @Test
    fun JumpBuffer_RefilledByAPress_CountsDown() {
        assertEquals(c.jumpBufferTime, LocomotionMath.jumpBuffer(0f, true, 0.1f, c))
        assertEquals(0.05f, LocomotionMath.jumpBuffer(0.15f, false, 0.1f, c), 1e-5f)
        assertEquals(0f, LocomotionMath.jumpBuffer(0.05f, false, 0.1f, c))
    }

    @Test
    fun AirVelocity_TurnsTowardTheStick_ByAtMostTheStep() {
        val v = LocomotionMath.airVelocity(Vector2f(0f, -6f), Vector3f(1f, 0f, 0f), 2f, 1f)
        assertEquals(1f, Vector2f(v).sub(0f, -6f).length() , 1e-4f, "moves by the step")
        assertTrue(v.x > 0f && v.y < 0f)
        val reached = LocomotionMath.airVelocity(Vector2f(0f, 0f), Vector3f(0f, 0f, 1f), 2f, 10f)
        assertEquals(Vector2f(0f, 2f), reached, "from a standstill: the stick's direction at the target speed")
    }
}

class LocomotionComponentTest {

    @Test
    fun Serialization_RoundTripKeepsTuning_NotRuntimeState() {
        val c = LocomotionComponent(walkSpeed = 1.5f, jumpHeight = 1.4f, lookStickSensitivity = 3f, animations = mapOf("IDLE" to "stand"))
        c.state = LocomotionState.RUN
        c.speed = 4f
        val json = Serializer().json
        val text = json.encodeToString(Component.serializer(), c)
        val back = json.decodeFromString(Component.serializer(), text) as LocomotionComponent
        assertEquals(1.5f, back.walkSpeed)
        assertEquals(1.4f, back.jumpHeight)
        assertEquals(3f, back.lookStickSensitivity)
        assertEquals(mapOf("IDLE" to "stand"), back.animations)
        assertEquals(LocomotionState.IDLE, back.state)
        assertEquals(0f, back.speed)
        assertFalse("speed" in text || "stateTime" in text, text)
    }

    @Test
    fun Preset_AppliesAndExportsEveryTuningValue() {
        val preset = LocomotionConfig(walkSpeed = 1f, runSpeed = 9f, jumpHeight = 1.3f, jumpBufferTime = 0.2f, jumpReleaseScale = 0.4f, airControl = 0.5f, look = LookTuning(4f, 0.2f), animations = mapOf("IDLE" to "x"))
        val c = locomotionOf(preset)
        val ground = GroundConfig(stepHeight = 0.5f)
        assertEquals(preset.copy(ground = ground), c.toPreset(ground))
        assertEquals(LookTuning(4f, 0.2f), c.look)
    }

    @Test
    fun Presets_ReadAPlainConfigOrTheOnFootSectionOfAGameConfig() {
        val plain = LocomotionPresets.write(null, LocomotionConfig(walkSpeed = 1.25f))
        assertEquals(1.25f, LocomotionPresets.read(plain).orFail().walkSpeed)

        val game = """{"startMounted": false, "onFoot": {"walkSpeed": 2.0}, "push": {"force": 3.0}}"""
        assertEquals(2f, LocomotionPresets.read(game).orFail().walkSpeed)
        val saved = LocomotionPresets.write(game, LocomotionConfig(walkSpeed = 3f))
        assertEquals(3f, LocomotionPresets.read(saved).orFail().walkSpeed)
        assertTrue("\"push\"" in saved && "\"startMounted\"" in saved, "the rest of the game config is kept: $saved")

        assertNull(LocomotionPresets.read("{not json"))
    }
}
