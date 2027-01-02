package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.MotionIntent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.events.MountRecalled
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.MountLaunch
import com.pafoid.skate.engine.gameplay.MountMath
import com.pafoid.skate.engine.gameplay.MountRequest
import com.pafoid.skate.engine.gameplay.ThrowTiming
import com.pafoid.skate.engine.getComponent
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.exp
import kotlin.reflect.KClass

/**
 * A ridden mount is carried at the rider's feet as a kinematic body that collides with nothing, and a free mount is a
 * normal dynamic body. [MountFollowSystem] places the drawn mount again from the final rider pose. Getting on while
 * carrying throws the mount down under the feet, and the rider keeps its speed.
 */
class MountSystem(
    private val events: EventSystem? = null,
    /** Whether this frame's press reloads the rider's weapon in hand; it is then not a recall too (both are on R). */
    private val takesReloadPress: (GameObject) -> Boolean = { false },
) : System() {

    override val runsAfter: List<KClass<out System>> get() = listOf(CharacterMotionSystem::class)

    /** The physics frame sync and the board's visual follow read the bodies after they moved. */
    override val runsBefore: List<KClass<out System>> get() = listOf(PhysicsFrameSystem::class, MountFollowSystem::class)

    private val riders = query(MountRiderComponent::class, RigidBody3D::class, nesting = Nesting.OUTERMOST)

    override fun update(dt: Float) {
        riders.forEach { go ->
            val rider = go.getComponent<MountRiderComponent>()?.takeIf { it.enabled } ?: return@forEach
            val character = go.getComponent<RigidBody3D>() ?: return@forEach
            val intent = go.getComponent<MotionIntent>()
            val scripted = scriptedRequest(go, rider)
            val request = intent?.mount?.takeIf { it != MountRequest.NONE } ?: scripted
            intent?.mount = MountRequest.NONE
            val mountObject = findMountObject(scene, rider.mountTargetName, go) ?: return@forEach
            val mount = mountObject.getComponent<RigidBody3D>() ?: return@forEach
            if (scripted != MountRequest.NONE) rider.mounted = scripted == MountRequest.MOUNT
            val input = go.getComponent<InputStateComponent>()
            val distance = mount.getWorldPosition().distance(character.getWorldPosition())
            if (input != null && recalls(input, rider, distance) && !takesReloadPress(go)) {
                recall(go, rider, mountObject, mount, character)
            }
            rider.flight.advance(dt)
            if (request == MountRequest.MOUNT) getOn(rider, mount, character)
            letGo(rider)
            syncMount(go, rider, mount, character)
            if (!rider.mounted && !rider.carried) slowDown(mount, rider.slowing * dt)
        }
    }

    private fun getOn(rider: MountRiderComponent, mount: RigidBody3D, character: RigidBody3D) =
        if (rider.carried) throwDown(rider, mount, character) else snapRiderOnto(rider, mount, character)

    private fun letGo(rider: MountRiderComponent) {
        if (rider.mounted) rider.carried = false else if (!rider.carried) rider.flight.stop()
    }

    /**
     * Takes [MountRiderComponent.requested] when the skate controller does not read it this frame
     * ([skateControllerReadsIntent]): an AI or cutscene skater, a disabled controller, a plain character. MOUNT snaps
     * the rider onto its mount, DISMOUNT just lets go; [update] sets [MountRiderComponent.mounted] once the mount is
     * found.
     */
    private fun scriptedRequest(go: GameObject, rider: MountRiderComponent): MountRequest {
        if (rider.requested == MountRequest.NONE || skateControllerReadsIntent(go)) return MountRequest.NONE
        return rider.requested.also { rider.requested = MountRequest.NONE }
    }

    private fun recalls(input: InputStateComponent, rider: MountRiderComponent, distance: Float): Boolean =
        !rider.down && MountMath.recall(
            input.recallPressed, rider.mounted, rider.carried, input.mountPressed, distance, rider.range,
        )

    private fun recall(
        go: GameObject, rider: MountRiderComponent, mountObject: GameObject, mount: RigidBody3D, character: RigidBody3D,
    ) {
        val from = mount.getWorldPosition()
        val to = Vector3f()
        val rotation = Quaternionf()
        MountCarry.handPose(go, rider, to, rotation)
        rider.carried = true
        rider.flight.call(from, mount.getRotation(), character.getWorldPosition(), rider.handling.recallSeconds)
        events?.publish(MountRecalled(go, mountObject, from, to))
    }

    private fun throwDown(rider: MountRiderComponent, mount: RigidBody3D, character: RigidBody3D) {
        val yaw = MotionMath.yawOfRotation(character.getRotation())
        val handling = rider.handling
        rider.flight.throwDown(
            mount.getWorldPosition(), mount.getRotation(), character.getWorldPosition(), yaw,
            rider.throwTiming ?: ThrowTiming(handling.throwSeconds), handling.throwAhead,
        )
        rider.carried = false
    }

    private fun snapRiderOnto(rider: MountRiderComponent, mount: RigidBody3D, character: RigidBody3D) {
        val yaw = MotionMath.yawOfRotation(mount.getRotation())
        character.rawBody?.setLocation(MountMath.riderFeet(mount.getWorldPosition(), yaw, rider.mountOffset))
        character.setRotation(Quaternionf().rotateY(yaw))
        character.linearVelocity = Vector3f()
        character.angularVelocity = Vector3f()
    }

    /** The mount carries its rider over the ground: a body that grips would hang on an edge it rolls off. */
    private fun slideOff(rider: MountRiderComponent, character: RigidBody3D) {
        val body = character.rawBody ?: return
        val friction = if (rider.mounted) 0f else character.friction
        if (body.friction != friction) body.friction = friction
    }

    private fun syncMount(go: GameObject, rider: MountRiderComponent, mount: RigidBody3D, character: RigidBody3D) {
        mount.collisionLayer = MountMath.MOUNT_LAYER
        val characterMask = MountMath.characterMask(character.collisionMask)
        if (character.collisionMask != characterMask) character.collisionMask = characterMask
        slideOff(rider, character)

        val state = MountMath.mountBodyState(rider.mounted || rider.carried)
        if (mount.collisionMask != state.collisionMask) mount.collisionMask = state.collisionMask
        mount.rawBody?.takeIf { it.isKinematic != state.kinematic }?.let {
            it.isKinematic = state.kinematic
            if (!state.kinematic) release(mount, character, rider.launch)
            rider.slowing = rider.launch?.slowing?.takeIf { !state.kinematic } ?: 0f
            rider.launch = null
        }
        if (!rider.mounted) rider.tilt.level()
        if (rider.carried) {
            val position = Vector3f()
            val rotation = Quaternionf()
            MountCarry.handPose(go, rider, position, rotation)
            rider.flight.towardHand(position, rotation)
            MountCarry.place(mount, position, rotation)
            return
        }
        if (!rider.mounted) return

        val yaw = MotionMath.yawOfRotation(character.getRotation())
        val feet = character.getWorldPosition()
        val pose = rider.tilt.pose(feet, yaw, rider.mountOffset, rider.hoverHeight)
        rider.flight.underFeet(pose.position, pose.rotation, feet, yaw)
        MountCarry.place(mount, pose.position, pose.rotation)
    }
}

/** From where it is drawn under its rider, so that a board in the middle of a flip flies on from there. */
private fun release(mount: RigidBody3D, character: RigidBody3D, launch: MountLaunch?) {
    if (launch == null) return rollOn(mount, character)
    val drawn = mount.gameObject
    val rider = character.gameObject
    if (drawn != null && rider != null) {
        val ahead = character.getWorldPosition().sub(rider.worldPosition)
        MountCarry.place(mount, ahead.add(drawn.worldPosition), drawn.worldRotation)
    }
    mount.linearVelocity = launch.velocity
    mount.angularVelocity = launch.spin
}

/** Only over the ground, so that it still falls and rolls down a slope. */
private fun slowDown(mount: RigidBody3D, share: Float) {
    val velocity = mount.linearVelocity
    if (share <= 0f || MotionMath.flatLength(velocity) < ROLLS) return
    val keeps = exp(-share)
    mount.linearVelocity = Vector3f(velocity).mul(keeps, 1f, keeps)
}

/** m/s; slower, its friction stops it. */
private const val ROLLS = 0.05f

/** Without its rider, at the speed of the ride. */
private fun rollOn(mount: RigidBody3D, character: RigidBody3D) {
    mount.linearVelocity = Vector3f(character.linearVelocity).setComponent(1, 0f)
}

internal fun findMountObject(scene: GameObject, name: String, self: GameObject): GameObject? =
    if (name.isBlank()) {
        null
    } else {
        (scene as? Scene)?.findByName(name, self) ?: scene.children.firstOrNull { it !== self && it.name == name }
    }

/** Distance from [character] to [rider]'s mount body, or NaN when the scene has none; 0 while it is carried. */
fun mountDistance(scene: GameObject, go: GameObject, rider: MountRiderComponent, character: RigidBody3D): Float =
    if (rider.carried && findMountObject(scene, rider.mountTargetName, go) != null) 0f else findMountObject(scene, rider.mountTargetName, go)?.getComponent<RigidBody3D>()
        ?.getWorldPosition()?.distance(character.getWorldPosition()) ?: Float.NaN
