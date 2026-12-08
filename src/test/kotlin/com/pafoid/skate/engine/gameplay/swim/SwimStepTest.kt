package com.pafoid.skate.engine.gameplay.swim

import com.pafoid.skate.engine.ecs.components.SwimComponent
import org.joml.Vector2f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** GPL-67 (GPL-29 g1): the swim rules, without ECS or GL. */
class SwimStepTest {
    private val dt = 1f / 60f
    private val c = SwimComponent()

    /** Chest deep with the head [headAbove] m out of the water. */
    private fun surface(headAbove: Float = c.surfaceHeadHeight, flow: Vector3f? = null) = SwimWater().set(true, 0.8f, -headAbove, flow)
    private fun under(headDepth: Float = 1.5f) = SwimWater().set(true, 1f, headDepth)

    private fun look(x: Float, y: Float, z: Float) = Vector3f(x, y, z).normalize()

    private fun run(input: SwimInput, water: SwimWater, seconds: Float = 2f): SwimMotion {
        var m: SwimMotion = SwimStep.update(c, input, water, dt)
        repeat((seconds / dt).toInt()) { m = SwimStep.update(c, input, water, dt) }
        return m
    }

    @Test
    fun ChestDeepEntry_Treads_ShallowWaterDoesNot() {
        assertEquals(SwimState.NONE, SwimStep.update(c, SwimInput(), SwimWater().set(true, 0.4f, -1f), dt).state, "waist deep: walks")
        val m = SwimStep.update(c, SwimInput(), SwimWater().set(true, 0.7f, -0.3f), dt)
        assertEquals(SwimState.TREAD, m.state)
        assertTrue(m.changed)
        assertNotNull(m.velocity)
    }

    @Test
    fun EnteringWithTheHeadUnder_IdlesUnderwater() {
        assertEquals(SwimState.UNDER_IDLE, SwimStep.update(c, SwimInput(), under(), dt).state)
    }

    @Test
    fun Treading_HoldsTheHeadAboveTheWater() {
        c.state = SwimState.TREAD
        assertEquals(0f, SwimStep.update(c, SwimInput(), surface(), dt).velocity!!.y, 1e-5f, "at its height: stays")
        assertTrue(SwimStep.update(c, SwimInput(), surface(headAbove = -0.2f), dt).velocity!!.y > 0f, "head under: floats up")
        val sinking = SwimStep.update(c, SwimInput(), surface(headAbove = 3f), dt).velocity!!.y
        assertEquals(-c.verticalSpeed, sinking, 1e-5f, "too high: settles, capped at the vertical speed")
    }

    @Test
    fun SurfaceSwim_IsCameraRelative_OnTheWaterPlane() {
        c.state = SwimState.TREAD
        val input = SwimInput(move = Vector2f(0f, 1f), cameraForward = look(1f, -0.3f, 0f), cameraRight = Vector3f(0f, 0f, 1f))
        val m = run(input, surface())
        assertEquals(SwimState.SURFACE_SWIM, m.state)
        val v = m.velocity!!
        assertEquals(c.surfaceSpeed, v.x, 1e-3f, "along the camera's forward, flattened")
        assertEquals(0f, v.z, 1e-3f)
        assertEquals(0f, v.y, 1e-3f, "stays on the surface though the camera looks a little down")
        assertEquals(Math.PI.toFloat() / 2f, m.targetYaw, 1e-3f, "faces where it swims (+X)")

        val right = run(input.copy(move = Vector2f(1f, 0f)), surface())
        assertEquals(c.surfaceSpeed, right.velocity!!.z, 1e-3f, "the stick's right is the camera's right")
    }

    @Test
    fun Sprint_SwimsFaster() {
        c.state = SwimState.TREAD
        val m = run(SwimInput(move = Vector2f(0f, 1f), sprint = true), surface())
        assertEquals(c.surfaceSprintSpeed, m.velocity!!.length(), 1e-3f)
        c.state = SwimState.UNDER_SWIM
        val under = run(SwimInput(move = Vector2f(0f, 1f), sprint = true), under())
        assertEquals(c.underSprintSpeed, under.velocity!!.length(), 1e-3f)
    }

    @Test
    fun Crouch_Dives_ThenSwimsUnder() {
        c.state = SwimState.TREAD
        val m = SwimStep.update(c, SwimInput(crouchHeld = true), surface(), dt)
        assertEquals(SwimState.DIVE, m.state)
        assertEquals(-c.diveDepth / c.diveTime, m.velocity!!.y, 1e-4f, "goes down to the dive depth over the dive time")
        assertTrue(m.pitch < 0f, "nose down")
        val after = run(SwimInput(), under(0.5f), seconds = c.diveTime + 0.1f)
        assertEquals(SwimState.UNDER_IDLE, after.state)
    }

    @Test
    fun LookingDownWhileSwimmingForward_Dives() {
        c.state = SwimState.SURFACE_SWIM
        val steep = look(0f, -0.8f, -0.6f) // 53° down
        assertEquals(SwimState.DIVE, SwimStep.update(c, SwimInput(move = Vector2f(0f, 1f), cameraForward = steep), surface(), dt).state)
        c.reset()
        c.state = SwimState.SURFACE_SWIM
        assertEquals(SwimState.SURFACE_SWIM, SwimStep.update(c, SwimInput(move = Vector2f(0f, -1f), cameraForward = steep), surface(), dt).state,
            "backing away does not dive")
    }

    @Test
    fun Underwater_TheStickSwimsWhereTheCameraLooks_PitchIncluded() {
        c.state = SwimState.UNDER_IDLE
        val down = look(0f, -0.6f, -0.8f)
        val m = run(SwimInput(move = Vector2f(0f, 1f), cameraForward = down), under())
        assertEquals(SwimState.UNDER_SWIM, m.state)
        assertEquals(0f, m.velocity!!.distance(Vector3f(down).mul(c.underSpeed)), 1e-3f, "along the view, down included")
        assertTrue(m.pitch < -20f, "the body pitches down with it: ${m.pitch}")

        val up = look(0f, 0.6f, -0.8f)
        val rising = run(SwimInput(move = Vector2f(0f, 1f), cameraForward = up), under())
        assertTrue(rising.velocity!!.y > 1f, "looking up swims up")
        assertTrue(rising.pitch > 20f)
    }

    @Test
    fun JumpRises_CrouchSinks_Underwater() {
        c.state = SwimState.UNDER_IDLE
        assertEquals(c.verticalSpeed, run(SwimInput(jumpHeld = true), under()).velocity!!.y, 1e-3f)
        assertEquals(-c.verticalSpeed, run(SwimInput(crouchHeld = true), under()).velocity!!.y, 1e-3f)
        assertEquals(SwimState.UNDER_IDLE, c.state, "rising and sinking without the stick stays idle")
        assertEquals(c.neutralDrift, run(SwimInput(), under()).velocity!!.y, 1e-3f, "no input: drifts")
    }

    @Test
    fun RisingToTheSurface_Surfaces_ThenTreads() {
        c.state = SwimState.UNDER_IDLE
        run(SwimInput(jumpHeld = true), under(), seconds = 1f)
        assertEquals(SwimState.SURFACING, SwimStep.update(c, SwimInput(jumpHeld = true), surface(headAbove = 0.05f), dt).state)
        assertEquals(SwimState.TREAD, run(SwimInput(), surface(), seconds = c.surfacingTime + 0.1f).state)
    }

    @Test
    fun SinkingWithTheHeadOut_DoesNotSurface() {
        c.state = SwimState.UNDER_IDLE
        assertEquals(SwimState.UNDER_IDLE, SwimStep.update(c, SwimInput(crouchHeld = true), surface(headAbove = 0.05f), dt).state)
    }

    @Test
    fun TheFlowCarriesTheSwimmer() {
        c.state = SwimState.TREAD
        val flow = Vector3f(1f, 0f, 0.5f)
        val m = run(SwimInput(), surface(flow = flow))
        assertEquals(1f, m.velocity!!.x, 1e-4f)
        assertEquals(0.5f, m.velocity!!.z, 1e-4f)
        c.followFlow = false
        assertEquals(0f, run(SwimInput(), surface(flow = flow)).velocity!!.x, 1e-4f)
    }

    @Test
    fun LeavingTheWater_StopsSwimming_WithHysteresis() {
        c.state = SwimState.TREAD
        assertEquals(SwimState.TREAD, SwimStep.update(c, SwimInput(), SwimWater().set(true, 0.5f, -0.6f), dt).state, "between exit and enter")
        val out = SwimStep.update(c, SwimInput(), SwimWater().set(true, 0.4f, -0.8f), dt)
        assertEquals(SwimState.NONE, out.state)
        assertTrue(out.changed)
        assertNull(out.velocity)
        c.state = SwimState.UNDER_SWIM
        assertEquals(SwimState.NONE, SwimStep.update(c, SwimInput(), SwimWater(), dt).state, "no water at all")
    }

    @Test
    fun NotAllowed_NeverSwims() {
        assertEquals(SwimState.NONE, SwimStep.update(c, SwimInput(allowed = false), under(), dt).state)
        c.state = SwimState.UNDER_SWIM
        assertEquals(SwimState.NONE, SwimStep.update(c, SwimInput(allowed = false), under(), dt).state, "mounting or a parkour move ends it")
    }
}
