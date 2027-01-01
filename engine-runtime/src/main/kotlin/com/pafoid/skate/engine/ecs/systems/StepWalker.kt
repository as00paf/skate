package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.MotionIntent
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.ground.GroundConfig
import com.pafoid.skate.engine.gameplay.ground.GroundDetector
import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.gameplay.ground.GroundMath
import com.pafoid.skate.engine.gameplay.ground.GroundMotion
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.gameplay.ground.StepAhead
import com.pafoid.skate.engine.gameplay.ground.StepClimb
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import org.joml.Vector3f

/**
 * Finds the step a character on foot is about to climb. One that steps up onto a step at a walk
 * ([TraversalComponent.stepUp]) runs over it instead, on every body; a native body takes the lower steps itself.
 */
internal class StepWalker(private val queries: GroundQueries) {

    private class Walk(val go: GameObject, val body: IPhysicsBody3D, val feet: Vector3f) {
        val velocity = CharacterBodies.velocity(body)
        val speed = GroundMath.horizontalLength(velocity.x, velocity.z)

        /** A walker the step already stops has no velocity of its own left, so what it asks for leads. */
        val heading = go.getComponent<MotionIntent>()?.takeIf { it.hasVelocity }?.velocity ?: velocity
        val traversal = go.getComponent<TraversalComponent>()?.takeIf { it.enabled && it.stepUp && !it.active }
        val runs = traversal != null && speed > traversal.climbTuning.stepUpMaxSpeed
    }

    fun track(go: GameObject, state: GroundStateComponent, body: IPhysicsBody3D, feet: Vector3f) {
        val walk = Walk(go, body, feet)
        val native = CharacterBodies.isNative(body)
        val over = runOver(walk, state)
        if (native && over == null) {
            state.climb.cancel()
            return
        }
        val low = if (native) null else find(walk, state.config)
        val step = low ?: over?.takeIf { walk.runs }?.let { high(walk, it, state.config) }
        val rising = GroundMotion.risingLimit(state.ground, walk.velocity)
        val standing = state.ground.standing && walk.velocity.y <= rising
        state.climb.track(feet, walk.heading, standing, step, over ?: state.config)
        if (state.climb.active) state.ground = GroundInfo(found = true, distance = 0f, grounded = true)
    }

    private fun find(walk: Walk, config: GroundConfig): StepAhead? {
        val mask = CharacterBodies.collisionMask(walk.body)
        return GroundDetector(config) { from, to -> queries.raycast(from, to, mask, walk.body)?.fraction }
            .findStep(walk.feet, walk.heading.x, walk.heading.z)
    }

    /** The reach of the steps it runs over, kept until the climb ends; null at a walk, when a STEP_UP takes them. */
    private fun runOver(walk: Walk, state: GroundStateComponent): GroundConfig? {
        val traversal = walk.traversal?.takeIf { walk.runs || state.climb.active } ?: return null
        val config = state.config
        val height = maxOf(config.stepHeight, traversal.bands.sanitized().stepMaxHeight + STEP_CLEARANCE)
        return config.copy(stepHeight = height, stepProbeDistance = runUp(walk, height, config))
    }

    private fun high(walk: Walk, over: GroundConfig, config: GroundConfig): StepAhead? {
        val own = (walk.body as? CharacterBody3D)?.takeIf(CharacterBodies::isNative)?.stepHeight ?: 0f
        val step = find(walk, over)?.takeIf { it.distance <= runUp(walk, it.height, config) } ?: return null
        return step.takeIf { it.height in own - STEP_SLACK..over.stepHeight - STEP_CLEARANCE + STEP_SLACK }
    }

    private fun runUp(walk: Walk, height: Float, config: GroundConfig): Float =
        maxOf(config.stepProbeDistance, StepClimb.runUp(height, walk.speed, config.maxSnapSpeed))

    private companion object {
        /** Metres above the highest step, so a ray over its top does not graze it: Bullet's hit a box 2 cm early. */
        const val STEP_CLEARANCE = 0.06f

        /** Metres a step may measure over the highest one, or under the highest a native body takes itself. */
        const val STEP_SLACK = 0.02f
    }
}
