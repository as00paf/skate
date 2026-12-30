package com.pafoid.skate.engine.ecs.systems

/** A [System] of any phase that is also called at the start of every fixed step, before the step's systems. */
interface FixedStepListener {
    /** Called as often as physics steps: at [SystemManager.fixedTimeStep], never while the simulation is frozen. */
    fun beforeFixedStep(fixedDt: Float)
}
