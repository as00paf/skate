package com.pafoid.skate.android.game

import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.project.Project
import org.junit.Assert.assertEquals
import org.junit.Test

class MobileTimingTest {
    private fun project() = Project(name = "p", projectPath = "p", defaultScene = "", scenesPath = emptyList())

    @Test
    fun theProjectsRateIsKept_andCatchUpIsCappedAtTwoSteps() {
        val systems = SystemManager()
        MobileTiming.apply(project().apply { physicsFPS = 120 }, systems)
        assertEquals(1f / 120f, systems.fixedTimeStep, 0f)
        assertEquals(2, systems.maxFixedSteps)
    }

    @Test
    fun aZeroRateKeepsTheEnginesStep_andALowerCapIsKept() {
        val systems = SystemManager().apply { maxFixedSteps = 1 }
        val step = systems.fixedTimeStep
        MobileTiming.apply(project().apply { physicsFPS = 0 }, systems)
        assertEquals(step, systems.fixedTimeStep, 0f)
        assertEquals(1, systems.maxFixedSteps)
    }
}
