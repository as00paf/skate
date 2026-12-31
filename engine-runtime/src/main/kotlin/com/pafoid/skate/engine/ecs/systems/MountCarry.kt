package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.hold.PalmGrip
import com.pafoid.skate.engine.animation.ik.CarryArm
import com.pafoid.skate.engine.animation.ik.CarrySide
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.CarriesByStance
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.MountMath
import com.pafoid.skate.engine.gameplay.appearance.SkeletonConfigs
import com.pafoid.skate.engine.gameplay.appearance.SocketMath
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.EulerMath
import org.joml.Matrix3f
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f

object MountCarry {

    /** The right palm, in the rider's heading frame, when the rider has no skeleton or no such socket (m). */
    val FALLBACK_HAND = Vector3f(-0.3f, 0.95f, 0f)

    private val ONE = Vector3f(1f, 1f, 1f)

    /** The hand that carries [go]'s mount, or null for a socket that is not a hand. */
    fun handOf(go: GameObject, rider: MountRiderComponent): CarrySide? = CarrySide.ofSocket(rider.carrySocket)
        ?.let { hand -> go.components.firstNotNullOfOrNull { it as? CarriesByStance }?.carrySide ?: hand }

    /** The world pose of [go]'s carried mount. */
    fun handPose(go: GameObject, rider: MountRiderComponent, position: Vector3f, rotation: Quaternionf) {
        val world = go.getComponent<Transform>()
            ?.let { Matrix4f().translationRotateScale(go.worldPosition, go.worldRotation, it.scale) } ?: Matrix4f()
        val side = handOf(go, rider)
        val skeleton = go.getComponent<SkeletonComponent>()
        val pose = skeleton?.pose
        val palm = if (side != null && pose != null) CarryArm.palm(pose.skeleton, pose.globalTransforms, side) else null
        val socket = if (side == null) skeleton?.let { socketMatrix(go, it, rider) } else null
        when {
            palm != null && side != null -> hang(rider, side, palm.on(world), position, rotation)
            socket != null -> {
                world.mul(socket)
                world.getTranslation(position)
                world.getNormalizedRotation(rotation)
            }
            else -> hang(rider, side ?: CarrySide.RIGHT, fallback(side, world), position, rotation)
        }
    }

    private fun fallback(side: CarrySide?, world: Matrix4f): PalmGrip {
        val yaw = MotionMath.yawOfRotation(world.getNormalizedRotation(Quaternionf()))
        val heading = Matrix4f().translation(world.getTranslation(Vector3f())).rotateY(yaw)
        val out = if (side == CarrySide.LEFT) -1f else 1f
        return PalmGrip(Vector3f(FALLBACK_HAND).mul(out, 1f, 1f), CarryArm.HANGING).on(heading)
    }

    /** Nose toward the thumb, top to the body, the palm on the underside. Left and right mirror each other. */
    private fun hang(
        rider: MountRiderComponent, side: CarrySide, palm: PalmGrip, position: Vector3f, rotation: Quaternionf,
    ) {
        val out = if (side == CarrySide.RIGHT) 1f else -1f
        val held = Matrix3f(Vector3f(0f, 0f, out), Vector3f(out, 0f, 0f), Vector3f(0f, 1f, 0f))
        val turn = rider.carryRotation
        rotation.set(palm.rotation).mul(Quaternionf().setFromNormalized(held))
            .mul(EulerMath.quatFromEulerDegrees(Vector3f(turn.x, turn.y * out, turn.z * out)))
        val grip = Vector3f(rider.carryOffset).sub(rider.handling.grip).mul(out, 1f, 1f)
        position.set(rotation.transform(grip)).add(palm.position)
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
        rider.flight.stop()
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
