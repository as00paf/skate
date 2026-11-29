package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.MotionIntent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.MountMath
import com.pafoid.skate.engine.gameplay.MountRequest
import com.pafoid.skate.engine.getComponent
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.reflect.KClass

/**
 * Places riders and their mounts (GPL-40d), after [CharacterMotionSystem] moved the rider: on the frame a rider gets on
 * (its [MotionIntent.mount] is [MountRequest.MOUNT]) the rider steps onto the deck; then a ridden mount is carried at
 * the rider's feet as a kinematic body that collides with nothing, and a free mount is a normal dynamic body.
 * [MountFollowSystem] places the drawn mount again from the final rider pose.
 */
class MountSystem : System(priority = ExecutionPriority.DEFAULT) {

    override val runsAfter: List<KClass<out System>> get() = listOf(CharacterMotionSystem::class)

    /** The physics frame sync and the board's visual follow read the bodies after they moved. */
    override val runsBefore: List<KClass<out System>> get() = listOf(PhysicsFrameSystem::class, MountFollowSystem::class)

    private val riders = query(MountRiderComponent::class, RigidBody3D::class, topLevelOnly = true)

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        riders.forEach { go ->
            val rider = go.getComponent<MountRiderComponent>()?.takeIf { it.enabled } ?: return@forEach
            val character = go.getComponent<RigidBody3D>() ?: return@forEach
            val intent = go.getComponent<MotionIntent>()
            val request = intent?.mount ?: MountRequest.NONE
            intent?.mount = MountRequest.NONE
            val mount = findMountObject(scene, rider.mountTargetName, go)?.getComponent<RigidBody3D>() ?: return@forEach
            if (request == MountRequest.MOUNT) snapRiderOnto(rider, mount, character)
            syncMount(rider, mount, character)
        }
    }

    /** On mount, the rider steps onto the deck: takes the mount's heading and stands so the mount sits at the offset. */
    private fun snapRiderOnto(rider: MountRiderComponent, mount: RigidBody3D, character: RigidBody3D) {
        val yaw = MotionMath.yawOfRotation(mount.getRotation())
        character.rawBody?.setLocation(MountMath.riderFeet(mount.getWorldPosition(), yaw, rider.mountOffset))
        character.setRotation(Quaternionf().rotateY(yaw))
        character.linearVelocity = Vector3f()
        character.angularVelocity = Vector3f()
    }

    /**
     * Keeps the mount consistent with the character: ridden, it is a kinematic body carried at the feet with the
     * character's heading that collides with nothing; otherwise it is a normal dynamic body left where it was.
     */
    private fun syncMount(rider: MountRiderComponent, mount: RigidBody3D, character: RigidBody3D) {
        mount.collisionLayer = MountMath.MOUNT_LAYER
        val characterMask = MountMath.characterMask(character.collisionMask)
        if (character.collisionMask != characterMask) character.collisionMask = characterMask

        val state = MountMath.mountBodyState(rider.mounted)
        if (mount.collisionMask != state.collisionMask) mount.collisionMask = state.collisionMask
        mount.rawBody?.let { if (it.isKinematic != state.kinematic) it.isKinematic = state.kinematic }
        if (!rider.mounted) return

        val yaw = MotionMath.yawOfRotation(character.getRotation())
        mount.rawBody?.setLocation(MountMath.mountPosition(character.getWorldPosition(), yaw, rider.mountOffset))
        mount.setRotation(Quaternionf().rotateY(yaw))
        mount.linearVelocity = Vector3f()
        mount.angularVelocity = Vector3f()
    }

    companion object {
        /** Distance from [character] to [rider]'s mount body, or NaN when the scene has none. */
        fun mountDistance(scene: GameObject, go: GameObject, rider: MountRiderComponent, character: RigidBody3D): Float =
            findMountObject(scene, rider.mountTargetName, go)?.getComponent<RigidBody3D>()
                ?.getWorldPosition()?.distance(character.getWorldPosition()) ?: Float.NaN
    }
}

/** The top-level object named [name] other than [self]: the mount a rider refers to (none for a blank name). */
internal fun findMountObject(scene: GameObject, name: String, self: GameObject): GameObject? =
    if (name.isBlank()) null else scene.children.firstOrNull { it !== self && it.name == name }
