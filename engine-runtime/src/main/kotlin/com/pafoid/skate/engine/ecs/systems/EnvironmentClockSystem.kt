package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import kotlin.reflect.KClass

/**
 * Also moves the clouds. Before physics, so buoyancy and rendering read the same time. Freezes while paused (fixed
 * steps do not run).
 */
class EnvironmentClockSystem : System() {
    override val runsInEditMode: Boolean get() = true

    override val phase: SystemPhase get() = SystemPhase.FIXED_UPDATE
    override val runsBefore: List<KClass<out System>> get() = listOf(PhysicsSystem::class)

    override fun fixedUpdate(fixedDt: Float) {
        val env = scene.getComponent<EnvironmentComponent>()
        env?.runtime?.stepAlpha = alphaSource
        env?.runtime?.step(fixedDt, running = scene.isRunning, animateInEditor = env.animateInEditor)
        scene.getComponent<CloudLayerComponent>()?.step(env, fixedDt, running = scene.isRunning)
    }

    private val alphaSource: () -> Float = { fixedStepAlpha }
}
