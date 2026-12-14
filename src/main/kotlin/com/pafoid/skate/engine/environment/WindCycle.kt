package com.pafoid.skate.engine.environment

import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import kotlin.math.abs

/** Calm → breeze → storm → calm. */
object WindCycle {
    enum class Step(val speed: Float, val gustStrength: Float, val turbulence: Float) {
        CALM(WindField.CALM, 0.2f, 0.1f),
        BREEZE(WindField.BREEZE, 0.4f, 0.3f),
        STORM(WindField.STORM, 0.6f, 0.8f),
    }

    fun stepOf(env: EnvironmentComponent): Step = Step.entries.minBy { abs(it.speed - env.windSpeed) }

    fun apply(env: EnvironmentComponent, step: Step) {
        env.windSpeed = step.speed
        env.windGustStrength = step.gustStrength
        env.windTurbulence = step.turbulence
    }

    fun next(env: EnvironmentComponent): Step {
        val all = Step.entries
        val next = all[(stepOf(env).ordinal + 1) % all.size]
        apply(env, next)
        return next
    }
}
