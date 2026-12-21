package com.pafoid.skate.android.game

import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.project.Project

object MobileTiming {
    const val MAX_FIXED_STEPS = 2

    fun apply(project: Project, systems: SystemManager) {
        if (project.physicsFPS > 0) systems.fixedTimeStep = 1f / project.physicsFPS
        systems.maxFixedSteps = minOf(systems.maxFixedSteps, MAX_FIXED_STEPS)
    }
}
