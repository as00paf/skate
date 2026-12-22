package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.ecs.components.Range
import kotlinx.serialization.Serializable

enum class Landing { NONE, ROLL, HARD }

/** Heights in metres of fall, speeds in m/s, times in seconds. */
@Serializable
data class LandingTuning(
    /** A fall from this height or more lands with a roll when moving, hard when standing still. */
    @field:Range(min = 0.0) var rollMinHeight: Float = 2.5f,
    /** Slower than this on landing is standing still. */
    @field:Range(min = 0.0) var rollMinSpeed: Float = 1.5f,
    @field:Range(min = 0.0) var rollTime: Float = 0.55f,
    /** Share of the landing speed the roll carries on with. */
    @field:Range(min = 0.0, max = 1.0) var rollSpeedKeep: Float = 0.85f,
    /** The stick does nothing for this long after a hard landing. */
    @field:Range(min = 0.0) var hardLandTime: Float = 0.35f,
)

object LandingMath {

    /** The height a fall from rest takes to reach [fallSpeed] (m/s, downward positive). */
    fun fallHeight(fallSpeed: Float, gravity: Float): Float =
        if (gravity <= 0f) 0f else fallSpeed * fallSpeed / (2f * gravity)

    fun on(fallSpeed: Float, gravity: Float, horizontalSpeed: Float, t: LandingTuning): Landing = when {
        fallHeight(fallSpeed, gravity) < t.rollMinHeight -> Landing.NONE
        horizontalSpeed >= t.rollMinSpeed -> Landing.ROLL
        else -> Landing.HARD
    }

    fun duration(landing: Landing, t: LandingTuning): Float = when (landing) {
        Landing.NONE -> 0f
        Landing.ROLL -> t.rollTime
        Landing.HARD -> t.hardLandTime
    }

    const val ROLL = "ROLL"
    const val HARD_LAND = "HARD_LAND"
}
