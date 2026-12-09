package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.locomotionOf
import com.pafoid.skate.engine.gameplay.ground.GroundConfig
import org.joml.Vector2f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** GPL-40c: on-foot rules (moved from `LocomotionBehaviorTest`) on a [LocomotionComponent], no window or GL. */
class LocomotionStepTest {
    private val dt = 0.016f
    private val step = LocomotionStep()
    private val c = LocomotionComponent()

    private fun stick(x: Float, y: Float, grounded: Boolean = true, jump: Boolean = false, sprint: Boolean = false) =
        CharacterInput(move = Vector2f(x, y), grounded = grounded, jumpPressed = jump, sprint = sprint)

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
        val v = m.horizontalVelocity!!
        assertTrue(v.z < 0f) // camera forward is -Z
        assertEquals(c.walkSpeed, v.length(), 1e-3f)
        assertEquals("walking", m.animation)
        assertEquals(c.walkSpeed, c.speed, 1e-3f, "the speed is kept on the component")
    }

    @Test
    fun Locomotion_FullStickOrSprintRuns() {
        assertEquals("RUN", step.update(c, stick(0f, 1f), dt).state)
        assertEquals("RUN", step.update(LocomotionComponent(), stick(0f, 0.3f, sprint = true), dt).state)
    }

    @Test
    fun Locomotion_JumpWindsUpThenAppliesImpulseOnce() {
        assertEquals("TAKEOFF", step.update(c, stick(0f, 0f, jump = true), dt).state)
        var impulses = 0
        var t = 0f
        while (t < c.takeOffTime + 0.1f) {
            val m = step.update(c, stick(0f, 0f), dt)
            if (m.impulse != null) {
                impulses++
                assertEquals(c.jumpImpulse, m.impulse!!.y)
                assertEquals("AIR", m.state)
            }
            t += dt
        }
        assertEquals(1, impulses)
    }

    @Test
    fun Locomotion_CoyoteTimeKeepsTheCharacterGroundedBriefly() {
        step.update(c, stick(0f, 0f, grounded = false), c.coyoteTime / 2f)
        assertEquals(LocomotionState.IDLE, c.state, "inside coyote time")
        step.update(c, stick(0f, 0f, grounded = false), c.coyoteTime)
        assertEquals(LocomotionState.AIR, c.state)
    }

    @Test
    fun Locomotion_LandingRequiresMinAirTime() {
        step.update(c, stick(0f, 0f, grounded = false), 0.2f) // leaves ground past coyote time
        assertEquals(LocomotionState.AIR, c.state)
        assertEquals("AIR", step.update(c, stick(0f, 0f, grounded = true), 0.01f).state) // too soon
        assertEquals("IDLE", step.update(c, stick(0f, 0f, grounded = true), 0.2f).state)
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

/** GPL-40c: the pure on-foot rules. */
class LocomotionMathTest {
    private val c = LocomotionComponent()

    @Test
    fun TargetSpeed_PerState_AndAirKeepsWhatIsAskedFor() {
        assertEquals(0f, LocomotionMath.targetSpeed(LocomotionState.IDLE, 1f, false, c))
        assertEquals(c.walkSpeed, LocomotionMath.targetSpeed(LocomotionState.WALK, 0.3f, false, c))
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
        // GPL-47: a key is all or nothing, so its full length must not pick run.
        assertFalse(LocomotionMath.wantsRun(1f, false, c, digital = true))
        assertTrue(LocomotionMath.wantsRun(1f, true, c, digital = true))
        assertEquals(c.walkSpeed, LocomotionMath.targetSpeed(LocomotionState.AIR, 1f, false, c, digital = true))
        assertEquals(c.runSpeed, LocomotionMath.targetSpeed(LocomotionState.AIR, 1f, true, c, digital = true))
    }

    @Test
    fun AirTime_AndJumpImpulseOnlyAtTakeOffEnd() {
        assertEquals(0f, LocomotionMath.airborneTime(1f, true, 0.1f))
        assertEquals(1.1f, LocomotionMath.airborneTime(1f, false, 0.1f), 1e-5f)
        assertEquals(c.jumpImpulse, LocomotionMath.jumpImpulse(true, LocomotionState.TAKEOFF, LocomotionState.AIR, c)!!.y)
        assertNull(LocomotionMath.jumpImpulse(true, LocomotionState.WALK, LocomotionState.AIR, c))
        assertNull(LocomotionMath.jumpImpulse(false, LocomotionState.TAKEOFF, LocomotionState.AIR, c))
    }
}

/** GPL-40c: the component is saved with its tuning only, and presets copy in and out. */
class LocomotionComponentTest {

    @Test
    fun Serialization_RoundTripKeepsTuning_NotRuntimeState() {
        val c = LocomotionComponent(walkSpeed = 1.5f, jumpImpulse = 250f, lookStickSensitivity = 3f, animations = mapOf("IDLE" to "stand"))
        c.state = LocomotionState.RUN
        c.speed = 4f
        val json = Serializer().json
        val text = json.encodeToString(Component.serializer(), c)
        val back = json.decodeFromString(Component.serializer(), text) as LocomotionComponent
        assertEquals(1.5f, back.walkSpeed)
        assertEquals(250f, back.jumpImpulse)
        assertEquals(3f, back.lookStickSensitivity)
        assertEquals(mapOf("IDLE" to "stand"), back.animations)
        assertEquals(LocomotionState.IDLE, back.state)
        assertEquals(0f, back.speed)
        assertFalse("speed" in text || "stateTime" in text, text)
    }

    @Test
    fun Preset_AppliesAndExportsEveryTuningValue() {
        val preset = LocomotionConfig(walkSpeed = 1f, runSpeed = 9f, airControl = 0.5f, look = LookTuning(4f, 0.2f), animations = mapOf("IDLE" to "x"))
        val c = locomotionOf(preset)
        val ground = GroundConfig(stepHeight = 0.5f)
        assertEquals(preset.copy(ground = ground), c.toPreset(ground))
        assertEquals(LookTuning(4f, 0.2f), c.look)
    }

    @Test
    fun Presets_ReadAPlainConfigOrTheOnFootSectionOfAGameConfig() {
        val plain = LocomotionPresets.write(null, LocomotionConfig(walkSpeed = 1.25f))
        assertEquals(1.25f, LocomotionPresets.read(plain)!!.walkSpeed)

        val game = """{"startMounted": false, "onFoot": {"walkSpeed": 2.0}, "push": {"force": 3.0}}"""
        assertEquals(2f, LocomotionPresets.read(game)!!.walkSpeed)
        val saved = LocomotionPresets.write(game, LocomotionConfig(walkSpeed = 3f))
        assertEquals(3f, LocomotionPresets.read(saved)!!.walkSpeed)
        assertTrue("\"push\"" in saved && "\"startMounted\"" in saved, "the rest of the game config is kept: $saved")

        assertNull(LocomotionPresets.read("{not json"))
    }
}
