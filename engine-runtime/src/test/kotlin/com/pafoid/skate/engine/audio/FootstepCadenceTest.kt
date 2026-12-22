package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.audio.FootstepCadence.Footing
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FootstepCadenceTest {

    private val config = SurfaceAudioConfig()
    private val dt = 1f / 60f

    private class Run(val cadence: FootstepCadence = FootstepCadence()) {
        var clock = 0f
        val sounds = mutableListOf<Pair<Float, SurfaceSoundKind>>()
    }

    private fun Run.frames(n: Int, speed: Float, footing: Footing = Footing.STANDING, vy: Float = 0f) = repeat(n) {
        clock += dt
        cadence.update(dt, clock, footing, Vector3f(speed, vy, 0f), config)?.let { sounds += clock to it }
    }

    private fun Run.steps() = sounds.count { it.second == SurfaceSoundKind.FOOTSTEP }

    @Test
    fun Walking_StepsOncePerStride_TheFirstAfterHalfAStride() {
        val run = Run()
        run.frames(600, speed = 2f)
        val stride = FootstepCadence.strideLength(2f, config)
        assertEquals((20f / stride + FootstepCadence.FIRST_STEP_PHASE).toInt(), run.steps())
        assertEquals(stride * 0.5f / 2f, run.sounds.first().first, dt * 1.5f)
    }

    @Test
    fun Sprinting_StepsFaster_WithALongerStride() {
        val walk = Run().apply { frames(600, speed = 1.5f) }
        val sprint = Run().apply { frames(600, speed = 7f) }
        assertTrue(sprint.steps() > walk.steps() * 2, "walk ${walk.steps()}, sprint ${sprint.steps()}")
        assertTrue(FootstepCadence.strideLength(7f, config) > FootstepCadence.strideLength(1.5f, config))
        assertEquals(config.maxStrideLength, FootstepCadence.strideLength(20f, config))
    }

    @Test
    fun StandingStillOrShuffling_MakesNoSteps() {
        val run = Run()
        run.frames(300, speed = 0f)
        run.frames(300, speed = config.minFootstepSpeed * 0.5f)
        assertEquals(0, run.steps())
    }

    @Test
    fun InTheAirOrMountedOrSwimming_MakesNoSteps() {
        val run = Run()
        run.frames(300, speed = 5f, footing = Footing.AIRBORNE)
        run.frames(300, speed = 5f, footing = Footing.OFF_FEET)
        assertTrue(run.sounds.isEmpty())
    }

    @Test
    fun AFootstepMarker_SilencesTheStride_UntilItTimesOut() {
        val run = Run()
        run.frames(1, speed = 3f)
        run.cadence.marker(run.clock)
        run.frames((config.footstepMarkerTimeout / dt).toInt() - 1, speed = 3f)
        assertEquals(0, run.steps(), "markers drive the steps")
        run.frames(60, speed = 3f)
        assertTrue(run.steps() > 0, "no marker for a while: the stride takes over")
    }

    @Test
    fun TouchingDownAfterAFall_Lands_AtTheFallSpeed() {
        val run = Run()
        run.frames(10, speed = 0f)
        run.frames(30, speed = 0f, footing = Footing.AIRBORNE, vy = -7f)
        run.frames(1, speed = 0f)
        assertEquals(listOf(SurfaceSoundKind.LAND), run.sounds.map { it.second })
        assertEquals(7f, run.cadence.impactSpeed, 1e-5f)
    }

    @Test
    fun ASmallDrop_DoesNotLand_AndStepsCarryOn() {
        val run = Run()
        run.frames(10, speed = 0f, footing = Footing.AIRBORNE, vy = -(config.minLandSpeed * 0.5f))
        run.frames(120, speed = 3f)
        assertTrue(run.sounds.none { it.second == SurfaceSoundKind.LAND })
        assertTrue(run.steps() > 0)
    }

    @Test
    fun AppearingOnTheGround_OrGettingOffABoard_DoesNotLand() {
        val run = Run()
        run.frames(1, speed = 0f, vy = -9f)
        run.frames(30, speed = 0f, footing = Footing.OFF_FEET, vy = -9f)
        run.frames(5, speed = 0f)
        assertTrue(run.sounds.isEmpty())
    }

    @Test
    fun FootstepGain_GrowsWithSpeed_FromTheMinimumToFull() {
        assertEquals(config.minFootstepGain, FootstepCadence.footstepGain(0f, config))
        assertEquals(1f, FootstepCadence.footstepGain(config.fullFootstepSpeed * 2f, config))
        assertTrue(FootstepCadence.footstepGain(5f, config) > FootstepCadence.footstepGain(2f, config))
    }
}
