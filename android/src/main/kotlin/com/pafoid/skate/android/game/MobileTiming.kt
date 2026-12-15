package com.pafoid.skate.android.game

import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.project.Project

/**
 * The fixed-step clock on a phone: the project's physics rate, with at most [MAX_FIXED_STEPS] catch-up steps a frame.
 * The desktop's 5 let a slow frame owe more steps, which make the next frame slower (the Showcase fell from 27 to
 * 17 fps on a Pixel 8 Pro); 2 is what 60 Hz physics needs at 30 fps, and a longer frame slows game time instead.
 */
object MobileTiming {
    const val MAX_FIXED_STEPS = 2

    fun apply(project: Project, systems: SystemManager) {
        if (project.physicsFPS > 0) systems.fixedTimeStep = 1f / project.physicsFPS
        systems.maxFixedSteps = minOf(systems.maxFixedSteps, MAX_FIXED_STEPS)
    }
}
