package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.MotionIntent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.ground.GroundMath
import com.pafoid.skate.engine.gameplay.ground.GroundMotion
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.reflect.KClass

/**
 * On a native `CharacterBody3D` the ground following is the character's own (it holds slopes and sticks to them), so
 * only the horizontal velocity, heading and jump are applied; its jump impulse is a velocity change of impulse / mass.
 * Only the steps it walks over ([GroundStateComponent.climb]) set its vertical velocity. An intent
 * with a vertical velocity (swimming) sets it in place of the ground following, on any body. The intent's mount
 * request is left for [MountSystem], which consumes it.
 */
class CharacterMotionSystem : System() {

    override val runsAfter: List<KClass<out System>> get() = listOf(LocomotionSystem::class)

    /** The mount placement, the physics frame sync and the board's visual follow read the body after it moved. */
    override val runsBefore: List<KClass<out System>> get() = listOf(MountSystem::class, PhysicsFrameSystem::class, MountFollowSystem::class)

    private val movers = query(
        MotionIntent::class, GroundStateComponent::class, IPhysicsBody3D::class,
        nesting = Nesting.OUTERMOST,
    )

    override fun update(dt: Float) {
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
            val velocity = CharacterBodies.velocity(body)
            velocity.y = intent.verticalVelocity
            body.linearVelocity = velocity
            ground.climb.cancel()
            ground.jumping = true
        } else if (!CharacterBodies.isNative(body)) {
            applyGround(intent, body, ground, rider, dt)
        } else if (ground.climb.active) {
            val velocity = CharacterBodies.velocity(body)
            walk(intent, ground, velocity, dt)?.let { body.linearVelocity = velocity.setComponent(1, it) }
        }

        if (!intent.targetYaw.isNaN()) {
            val current = MotionMath.yawOfRotation(body.getRotation())
            val yaw = if (intent.snapYaw) intent.targetYaw else MotionMath.smoothAngle(current, intent.targetYaw, intent.yawRate, dt)
            body.setRotation(Quaternionf().rotateY(yaw))
        }

        intent.impulse?.let {
            body.applyImpulse(it)
            ground.jumping = true
        }
    }

    private fun applyGround(
        intent: MotionIntent,
        body: IPhysicsBody3D,
        ground: GroundStateComponent,
        rider: MountRiderComponent?,
        dt: Float,
    ) {
        val velocity = CharacterBodies.velocity(body)
        val ridden = rider?.takeIf { it.mounted || it.steppingOff }
        val weight = CharacterInputs.gravityOn(scene, body) * fixedTimeStep
        val followed = ridden != null && ride(intent, ground, ridden, velocity, weight)
        val vertical = if (followed) null else walk(intent, ground, velocity, dt)
        if (vertical != null) velocity.y = vertical
        if (ridden != null || vertical != null) body.linearVelocity = velocity
    }

    /** False when the mount is in the air: [velocity] then only lost its share along the slope. */
    private fun ride(
        intent: MotionIntent, ground: GroundStateComponent, rider: MountRiderComponent, velocity: Vector3f,
        weight: Float,
    ): Boolean {
        if (intent.impulse == null && !rider.letsGo) {
            return rider.surface.follow(ground.ground, rider.hoverHeight, velocity, intent.hasVelocity, weight)
        }
        rider.surface.leave(velocity, alongSurface = intent.hasVelocity)
        return false
    }

    private fun walk(intent: MotionIntent, ground: GroundStateComponent, velocity: Vector3f, dt: Float): Float? {
        val config = ground.config
        if (intent.impulse != null) ground.climb.cancel()
        return when {
            intent.impulse != null -> null
            ground.climb.active -> {
                val speed = GroundMath.horizontalLength(velocity.x, velocity.z)
                ground.climb.ask(speed, dt, config.maxSnapSpeed)
            }
            else -> {
                val follows = ground.wasGrounded && !ground.atEdge
                GroundMotion.verticalVelocity(config, ground.ground, follows, velocity, dt)
            }
        }
    }
}
