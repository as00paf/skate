package com.pafoid.skate.engine.gameplay.swim

import com.pafoid.skate.engine.ecs.components.SwimComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.sin

/** GPL-69 (GPL-29 g3): wading out, the hop at the surface and the running dive-in, without ECS or GL. */
class SwimEntryExitTest {
    private val dt = 1f / 60f
    private val c = SwimComponent()

    /** A running jump: 5 m/s forward along +X, falling at 3 m/s. */
    private val runningJump = SwimInput(bodyVelocity = Vector3f(5f, -3f, 0f))

    private fun touching(headDepth: Float = -1.5f, depth: Float = 4f) = SwimWater().set(true, 0.1f, headDepth, depth = depth)

    @Test
    fun WadingUpASlope_ReturnsToLocomotion_WithoutFlicker() {
        c.state = SwimState.TREAD
        val states = ArrayList<SwimState>()
        // Five seconds walking up a rising floor: the share under water falls from 0.7 to 0.2, with ripples of ±0.06.
        val frames = 300
        repeat(frames) { i ->
            val fraction = 0.7f - 0.5f * i / frames + 0.06f * sin(i * 0.9f)
            states += SwimStep.update(c, SwimInput(), SwimWater().set(true, fraction, -1f), dt).state
        }
        val changes = states.zipWithNext().count { (a, b) -> a != b }
        assertEquals(1, changes, "one change, out of the water: $states")
        assertEquals(SwimState.NONE, states.last())
    }

    @Test
    fun WadingIntoTheDeep_StartsSwimmingOnce() {
        val states = (0 until 300).map { i ->
            val fraction = 0.3f + 0.5f * i / 300 + 0.06f * sin(i * 0.9f)
            SwimStep.update(c, SwimInput(), SwimWater().set(true, fraction, -1f), dt).state
        }
        assertEquals(1, states.zipWithNext().count { (a, b) -> (a == SwimState.NONE) != (b == SwimState.NONE) })
    }

    @Test
    fun JumpAtTheSurface_Hops_ThenTheFloatHoldsAgain() {
        c.state = SwimState.TREAD
        val water = SwimWater().set(true, 0.8f, -c.surfaceHeadHeight)
        assertEquals(0f, SwimStep.update(c, SwimInput(), water, dt).velocity!!.y, 1e-5f)
        assertEquals(c.hopSpeed, SwimStep.update(c, SwimInput(jumpPressed = true), water, dt).velocity!!.y, 1e-5f, "the hop")
        repeat((c.hopTime / dt).toInt() - 2) {
            assertEquals(c.hopSpeed, SwimStep.update(c, SwimInput(), water, dt).velocity!!.y, 1e-5f, "pushes for the hop time")
        }
        repeat(3) { SwimStep.update(c, SwimInput(), water, dt) }
        assertEquals(0f, SwimStep.update(c, SwimInput(), water, dt).velocity!!.y, 1e-5f, "then floats at its height")
        assertEquals(SwimState.TREAD, c.state)
    }

    @Test
    fun RunningJumpIntoDeepWater_DivesIn_AlongTheArc_AndEndsUnderwater() {
        val first = SwimStep.update(c, runningJump, touching(), dt)
        assertEquals(SwimState.DIVE_IN, first.state)
        assertTrue(first.changed)
        val v = first.velocity!!
        assertTrue(v.x > 2f, "forward along the run (+X): $v")
        assertEquals(0f, v.z, 1e-3f)
        val length = SwimDive.length(SwimDive.FALLBACK)
        var t = dt
        var lowest = 0f
        // The share under water stays under the exit share: the dive does not stop for it.
        while (t < length - dt) {
            val m = SwimStep.update(c, SwimInput(), touching(), dt)
            assertEquals(SwimState.DIVE_IN, m.state)
            lowest = minOf(lowest, m.velocity!!.y)
            t += dt
        }
        assertTrue(lowest < -2f, "head first, down: $lowest")
        assertTrue(c.pitch < -20f, "nose down: ${c.pitch}")
        repeat(5) { SwimStep.update(c, SwimInput(), SwimWater().set(true, 1f, 0.5f), dt) }
        assertEquals(SwimState.UNDER_IDLE, c.state)
    }

    @Test
    fun ADiveInThatEndsWithTheHeadOut_Treads() {
        SwimStep.update(c, runningJump, touching(), dt)
        repeat((SwimDive.length(SwimDive.FALLBACK) / dt).toInt() + 2) { SwimStep.update(c, SwimInput(), SwimWater().set(true, 0.8f, -0.2f), dt) }
        assertEquals(SwimState.TREAD, c.state)
    }

    @Test
    fun ShallowWater_ASlowStep_OrNoFall_DoNotDiveIn() {
        assertEquals(SwimState.NONE, SwimStep.update(c, runningJump, touching(depth = 1f), dt).state, "shallow: lands and wades")
        assertEquals(SwimState.NONE, SwimStep.update(c, SwimInput(bodyVelocity = Vector3f(1f, -3f, 0f)), touching(), dt).state, "walking in")
        assertEquals(SwimState.NONE, SwimStep.update(c, SwimInput(bodyVelocity = Vector3f(5f, 0f, 0f)), touching(), dt).state, "running in")
        assertEquals(SwimState.NONE, SwimStep.update(c, runningJump, SwimWater().set(false, 0f, 0f), dt).state, "not in water yet")
    }

    @Test
    fun ARider_FallsOff_OverWaterDeepEnoughToSwim_NotOverAShallowOne_NorHighAboveIt() {
        val deep = c.bodyHeight * c.enterFraction
        assertTrue(SwimStep.ridesIntoDeepWater(c, feetAboveSurface = 0.1f, depth = 3f), "on a floating board in a basin")
        assertTrue(SwimStep.ridesIntoDeepWater(c, feetAboveSurface = -0.5f, depth = deep))
        assertTrue(!SwimStep.ridesIntoDeepWater(c, feetAboveSurface = 0.1f, depth = deep - 0.1f), "wading depth: rides on")
        assertTrue(!SwimStep.ridesIntoDeepWater(c, feetAboveSurface = 1f, depth = 3f), "jumping over it")
    }

    @Test
    fun TheDive_FollowsTheClipFromItsApex_TurnedToTheHeading() {
        val clip = SwimDive.FALLBACK
        assertEquals(0.3f, SwimDive.apexTime(clip), 0.03f)
        assertEquals(0.9f, SwimDive.length(clip), 0.03f)
        val ahead = SwimDive.velocity(clip, 0f, dt, 0f, Vector3f())
        assertEquals(4.04f / 1.2f, ahead.z, 0.05f, "the clip's forward speed, along +Z")
        assertEquals(0f, ahead.y, 0.1f, "level at the apex")
        val east = SwimDive.velocity(clip, 0f, dt, (PI / 2).toFloat(), Vector3f())
        assertEquals(ahead.z, east.x, 1e-4f, "turned to +X")
        assertTrue(SwimDive.velocity(clip, 0.8f, dt, 0f, Vector3f()).y < -3f, "steep at the end")
    }
}
