package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.MountMath
import com.pafoid.skate.engine.gameplay.appearance.SkeletonConfigs
import com.pafoid.skate.engine.gameplay.appearance.SocketMath
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.toRadiansF
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f

object MountCarry {

    /** Where a carried mount sits, in the rider's heading frame, when the rider has no skeleton or no such socket (m). */
    val FALLBACK_HAND = Vector3f(0.35f, 1.0f, 0f)

    private val ONE = Vector3f(1f, 1f, 1f)

    /**
     * [go]'s world pose. Without a skeleton or the socket, at [FALLBACK_HAND] in the rider's heading frame.
     */
    fun handPose(go: GameObject, rider: MountRiderComponent, position: Vector3f, rotation: Quaternionf) {
        val transform = go.getComponent<Transform>()
        val world = if (transform != null) {
            Matrix4f().translationRotateScale(go.worldPosition, go.worldRotation, transform.scale)
        } else {
            Matrix4f()
        }
        val skeleton = go.getComponent<SkeletonComponent>()
        val model = skeleton?.let { socketMatrix(go, it, rider) }
        if (model != null) {
            world.mul(model)
            world.getTranslation(position)
            world.getNormalizedRotation(rotation)
            return
        }
        val origin = world.getTranslation(Vector3f())
        val yaw = MotionMath.yawOfRotation(world.getNormalizedRotation(Quaternionf()))
        position.set(FALLBACK_HAND).add(rider.carryOffset).rotateY(yaw).add(origin)
        val r = rider.carryRotation
        rotation.rotationY(yaw).rotateXYZ(r.x.toRadiansF(), r.y.toRadiansF(), r.z.toRadiansF())
    }

    private fun socketMatrix(go: GameObject, skeleton: SkeletonComponent, rider: MountRiderComponent): Matrix4f? {
        val resolved = runCatching { SkeletonConfigs.resolve(SkeletonConfigs.configOf(go), skeleton.pose.skeleton) }.getOrNull() ?: return null
        val socket = resolved.config.socket(rider.carrySocket) ?: return null
        val bone = resolved.boneOf(socket.name) ?: return null
        val global = skeleton.pose.globalTransforms.getOrNull(bone) ?: return null
        return SocketMath.attachment(global, socket, rider.carryOffset, rider.carryRotation, ONE)
    }

    fun place(mount: RigidBody3D, position: Vector3f, rotation: Quaternionf) {
        mount.rawBody?.setLocation(position)
        mount.setRotation(rotation)
        mount.linearVelocity = Vector3f()
        mount.angularVelocity = Vector3f()
    }

    /** A free body again that collides with everything (water makes it float). False when nothing was carried. */
    fun drop(go: GameObject): Boolean {
        val rider = go.getComponent<MountRiderComponent>() ?: return false
        if (!rider.carried) return false
        rider.carried = false
        val scene = generateSequence(go) { it.parent }.last()
        val mount = findMountObject(scene, rider.mountTargetName, go)?.getComponent<RigidBody3D>() ?: return true
        val state = MountMath.mountBodyState(false)
        mount.collisionMask = state.collisionMask
        mount.rawBody?.let { if (it.isKinematic != state.kinematic) it.isKinematic = state.kinematic }
        mount.linearVelocity = Vector3f()
        mount.angularVelocity = Vector3f()
        return true
    }
}
