package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.MotionIntent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.events.MountRecalled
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
 *
 * GPL-71 (GPL-29 §6B): the recall action ([InputStateComponent.recallPressed]) brings the mount, wherever it is, into
 * the hand of a rider that neither rides nor carries it ([MountMath.recall]): it is [MountRiderComponent.carried], a
 * kinematic body that collides with nothing and follows the hand ([MountCarry]), with a [puff] at both ends and a
 * [MountRecalled] event. Getting on while carrying drops it under the feet first. A mount neither ridden nor carried is
 * left where it is: in water it floats (its body's buoyancy) until recalled.
 */
class MountSystem(
    private val events: EventSystem? = null,
    /** A small burst at a world point (the engine plays a dust puff), at the mount's old place and in the hand. */
    private val puff: ((Vector3f) -> Unit)? = null,
) : System(priority = ExecutionPriority.DEFAULT) {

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
            val mountObject = findMountObject(scene, rider.mountTargetName, go) ?: return@forEach
            val mount = mountObject.getComponent<RigidBody3D>() ?: return@forEach
            val input = go.getComponent<InputStateComponent>()
            if (input != null && MountMath.recall(input.recallPressed, rider.mounted, rider.carried, input.mountPressed,
                    mount.getWorldPosition().distance(character.getWorldPosition()), rider.range)) {
                recall(go, rider, mountObject, mount)
            }
            if (request == MountRequest.MOUNT) {
                if (rider.carried) dropUnderFeet(rider, mount, character)
                snapRiderOnto(rider, mount, character)
            }
            if (rider.mounted) rider.carried = false
            syncMount(go, rider, mount, character)
        }
    }

    /** Moves the mount into [go]'s hand at once and marks it carried. */
    private fun recall(go: GameObject, rider: MountRiderComponent, mountObject: GameObject, mount: RigidBody3D) {
        val from = mount.getWorldPosition()
        val to = Vector3f()
        val rotation = Quaternionf()
        MountCarry.handPose(go, rider, to, rotation)
        rider.carried = true
        MountCarry.place(mount, to, rotation)
        puff?.invoke(Vector3f(from))
        puff?.invoke(Vector3f(to))
        events?.publish(MountRecalled(go, mountObject, from, Vector3f(to)))
    }

    /** Getting on from the hand: the mount goes under the feet with the rider's heading, as if it lay there. */
    private fun dropUnderFeet(rider: MountRiderComponent, mount: RigidBody3D, character: RigidBody3D) {
        val yaw = MotionMath.yawOfRotation(character.getRotation())
        MountCarry.place(mount, MountMath.mountPosition(character.getWorldPosition(), yaw, rider.mountOffset), Quaternionf().rotateY(yaw))
        rider.carried = false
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
    private fun syncMount(go: GameObject, rider: MountRiderComponent, mount: RigidBody3D, character: RigidBody3D) {
        mount.collisionLayer = MountMath.MOUNT_LAYER
        val characterMask = MountMath.characterMask(character.collisionMask)
        if (character.collisionMask != characterMask) character.collisionMask = characterMask

        val state = MountMath.mountBodyState(rider.mounted || rider.carried)
        if (mount.collisionMask != state.collisionMask) mount.collisionMask = state.collisionMask
        mount.rawBody?.let { if (it.isKinematic != state.kinematic) it.isKinematic = state.kinematic }
        if (rider.carried) {
            val position = Vector3f()
            val rotation = Quaternionf()
            MountCarry.handPose(go, rider, position, rotation)
            MountCarry.place(mount, position, rotation)
            return
        }
        if (!rider.mounted) return

        val yaw = MotionMath.yawOfRotation(character.getRotation())
        mount.rawBody?.setLocation(MountMath.mountPosition(character.getWorldPosition(), yaw, rider.mountOffset))
        mount.setRotation(Quaternionf().rotateY(yaw))
        mount.linearVelocity = Vector3f()
        mount.angularVelocity = Vector3f()
    }
}

/** The top-level object named [name] other than [self]: the mount a rider refers to (none for a blank name). */
internal fun findMountObject(scene: GameObject, name: String, self: GameObject): GameObject? =
    if (name.isBlank()) null else scene.children.firstOrNull { it !== self && it.name == name }

/** Distance from [character] to [rider]'s mount body, or NaN when the scene has none; 0 while it is carried. */
fun mountDistance(scene: GameObject, go: GameObject, rider: MountRiderComponent, character: RigidBody3D): Float =
    if (rider.carried && findMountObject(scene, rider.mountTargetName, go) != null) 0f else findMountObject(scene, rider.mountTargetName, go)?.getComponent<RigidBody3D>()
        ?.getWorldPosition()?.distance(character.getWorldPosition()) ?: Float.NaN
