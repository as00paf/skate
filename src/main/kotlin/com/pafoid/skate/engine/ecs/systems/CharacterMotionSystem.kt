package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.MotionIntent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.MountMath
import com.pafoid.skate.engine.gameplay.MountRequest
import com.pafoid.skate.engine.gameplay.Mountable
import com.pafoid.skate.engine.gameplay.ground.GroundMotion
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.reflect.KClass

/**
 * Applies each character's pending [MotionIntent] to its body (GPL-40c): horizontal velocity, ground following
 * (slopes, steps, snapping; hovering at ride height while mounted), heading and impulse. Then, until `MountSystem`
 * (GPL-40d), it places a ridden mount: the rider steps onto the deck on a mount request, and the board follows.
 */
class CharacterMotionSystem : System(priority = ExecutionPriority.DEFAULT) {

    override val runsAfter: List<KClass<out System>> get() = listOf(PlayerMotionSystem::class, LocomotionSystem::class)

    /** The physics frame sync and the board's visual follow read the body after it moved. */
    override val runsBefore: List<KClass<out System>> get() = listOf(PhysicsFrameSystem::class, MountFollowSystem::class)

    private val movers = query(MotionIntent::class, GroundStateComponent::class, IPhysicsBody3D::class, topLevelOnly = true)

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        movers.forEach { go ->
            val intent = go.getComponent<MotionIntent>()?.takeIf { it.pending } ?: return@forEach
            val ground = go.getComponent<GroundStateComponent>() ?: return@forEach
            val body = go.components.firstNotNullOfOrNull { it as? IPhysicsBody3D } ?: return@forEach
            val mountable = go.getComponent<PlayerController>()?.behavior as? Mountable
            apply(intent, body, ground, mountable, dt)

            val character = body as? RigidBody3D
            val mount = mountable?.let { findMountObject(scene, it.mountTargetName, go)?.getComponent<RigidBody3D>() }
            if (mountable != null && mount != null && character != null) {
                if (intent.mount == MountRequest.MOUNT) snapRiderOnto(mountable, mount, character)
                syncMount(mountable, mount, character)
            }
            intent.pending = false
        }
    }

    private fun apply(intent: MotionIntent, body: IPhysicsBody3D, ground: GroundStateComponent, mountable: Mountable?, dt: Float) {
        if (intent.hasVelocity) {
            val velocity = body.linearVelocity
            velocity.x = intent.velocity.x
            velocity.z = intent.velocity.z
            body.linearVelocity = velocity
        }
        applyGround(intent, body, ground, mountable, dt)

        if (!intent.targetYaw.isNaN()) {
            val current = MotionMath.yawOfRotation(body.getRotation())
            val yaw = if (intent.snapYaw) intent.targetYaw else MotionMath.smoothAngle(current, intent.targetYaw, intent.yawRate, dt)
            body.setRotation(Quaternionf().rotateY(yaw))
        }

        intent.impulse?.let { body.applyImpulse(it) }
    }

    /** Follows slopes, climbs steps and snaps to the ground by adjusting vertical velocity. */
    private fun applyGround(intent: MotionIntent, body: IPhysicsBody3D, ground: GroundStateComponent, mountable: Mountable?, dt: Float) {
        val velocity = body.linearVelocity
        if (mountable != null && mountable.mounted && intent.impulse == null) {
            MountMath.hoverVelocity(ground.ground.found, ground.ground.distance, mountable.rideHeight)?.let {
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

    /** On mount, the rider steps onto the deck: takes the board's heading and stands so the board sits at the mount offset. */
    private fun snapRiderOnto(mountable: Mountable, mount: RigidBody3D, character: RigidBody3D) {
        val yaw = MotionMath.yawOfRotation(mount.getRotation())
        character.rawBody?.setLocation(MountMath.riderFeet(mount.getWorldPosition(), yaw, mountable.mountOffset))
        character.setRotation(Quaternionf().rotateY(yaw))
        character.linearVelocity = Vector3f()
        character.angularVelocity = Vector3f()
    }

    /**
     * Keeps the mount consistent with the character: ridden, it is a kinematic body carried at the feet with the
     * character's heading that collides with nothing; otherwise it is a normal dynamic body left where it was.
     * The rendered board is placed again from the final rider pose by [MountFollowSystem].
     */
    private fun syncMount(mountable: Mountable, mount: RigidBody3D, character: RigidBody3D) {
        mount.collisionLayer = MountMath.MOUNT_LAYER
        val characterMask = MountMath.characterMask(character.collisionMask)
        if (character.collisionMask != characterMask) character.collisionMask = characterMask

        val state = MountMath.mountBodyState(mountable.mounted)
        if (mount.collisionMask != state.collisionMask) mount.collisionMask = state.collisionMask
        mount.rawBody?.let { if (it.isKinematic != state.kinematic) it.isKinematic = state.kinematic }
        if (!mountable.mounted) return

        val yaw = MotionMath.yawOfRotation(character.getRotation())
        mount.rawBody?.setLocation(MountMath.mountPosition(character.getWorldPosition(), yaw, mountable.mountOffset))
        mount.setRotation(Quaternionf().rotateY(yaw))
        mount.linearVelocity = Vector3f()
        mount.angularVelocity = Vector3f()
    }
}

/** The top-level object named [name] other than [self]: the mount a [Mountable] character refers to. */
internal fun findMountObject(scene: GameObject, name: String, self: GameObject): GameObject? =
    scene.children.firstOrNull { it !== self && it.name == name }
