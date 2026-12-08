package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.MotionIntent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.MountMath
import com.pafoid.skate.engine.gameplay.ground.GroundMotion
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import org.joml.Quaternionf
import kotlin.reflect.KClass

/**
 * Applies each character's pending [MotionIntent] to its body (GPL-40c): horizontal velocity, ground following
 * (slopes, steps, snapping; hovering at ride height while mounted), heading and impulse. [MountSystem] then places a
 * ridden mount. The intent's mount request is left for [MountSystem], which consumes it.
 *
 * On a native `CharacterBody3D` (Jolt, GPL-60) the ground following is the character's own (it walks steps, holds
 * slopes and sticks to the floor), so only the horizontal velocity, heading and jump are applied; its jump impulse is
 * a velocity change of impulse / mass.
 *
 * An intent with a vertical velocity (swimming, GPL-29) sets it in place of the ground following, on any body.
 */
class CharacterMotionSystem : System(priority = ExecutionPriority.DEFAULT) {

    override val runsAfter: List<KClass<out System>> get() = listOf(LocomotionSystem::class)

    /** The mount placement, the physics frame sync and the board's visual follow read the body after it moved. */
    override val runsBefore: List<KClass<out System>> get() = listOf(MountSystem::class, PhysicsFrameSystem::class, MountFollowSystem::class)

    private val movers = query(MotionIntent::class, GroundStateComponent::class, IPhysicsBody3D::class, topLevelOnly = true)

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        movers.forEach { go ->
            val intent = go.getComponent<MotionIntent>()?.takeIf { it.pending } ?: return@forEach
            val ground = go.getComponent<GroundStateComponent>() ?: return@forEach
            val body = go.components.firstNotNullOfOrNull { it as? IPhysicsBody3D } ?: return@forEach
            val rider = go.getComponent<MountRiderComponent>()?.takeIf { it.enabled }
            apply(intent, body, ground, rider, dt)
            intent.pending = false
        }
    }

    private fun apply(intent: MotionIntent, body: IPhysicsBody3D, ground: GroundStateComponent, rider: MountRiderComponent?, dt: Float) {
        if (intent.hasVelocity) {
            val velocity = CharacterBodies.velocity(body)
            velocity.x = intent.velocity.x
            velocity.z = intent.velocity.z
            body.linearVelocity = velocity
        }
        if (!intent.verticalVelocity.isNaN()) {
            // Swimming (GPL-29): the swim sets the whole velocity, no ground following.
            val velocity = CharacterBodies.velocity(body)
            velocity.y = intent.verticalVelocity
            body.linearVelocity = velocity
        } else if (!CharacterBodies.isNative(body)) {
            applyGround(intent, body, ground, rider, dt)
        }

        if (!intent.targetYaw.isNaN()) {
            val current = MotionMath.yawOfRotation(body.getRotation())
            val yaw = if (intent.snapYaw) intent.targetYaw else MotionMath.smoothAngle(current, intent.targetYaw, intent.yawRate, dt)
            body.setRotation(Quaternionf().rotateY(yaw))
        }

        intent.impulse?.let { body.applyImpulse(it) }
    }

    /** Follows slopes, climbs steps and snaps to the ground by adjusting vertical velocity. */
    private fun applyGround(intent: MotionIntent, body: IPhysicsBody3D, ground: GroundStateComponent, rider: MountRiderComponent?, dt: Float) {
        val velocity = CharacterBodies.velocity(body)
        if (rider != null && rider.mounted && intent.impulse == null) {
            MountMath.hoverVelocity(ground.ground.found, ground.ground.distance, rider.hoverHeight)?.let {
                velocity.y = it
                body.linearVelocity = velocity
                return
            }
        }
        val vy = GroundMotion.verticalVelocity(
            config = ground.config,
            ground = ground.ground,
            step = ground.stepAhead,
            wasGrounded = ground.wasGrounded,
            currentVy = velocity.y,
            horizontalX = velocity.x,
            horizontalZ = velocity.z,
            jumping = intent.impulse != null,
            dt = dt,
        ) ?: return
        velocity.y = vy
        body.linearVelocity = velocity
    }
}
