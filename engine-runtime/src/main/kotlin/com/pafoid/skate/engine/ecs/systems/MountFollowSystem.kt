package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.MountMath
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.toDegreesF
import com.pafoid.skate.engine.utils.toRadiansF
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * Runs after physics has written the rider's interpolated pose for this frame, so the drawn board never trails the
 * rider by a physics step.
 */
class MountFollowSystem : System(priority = ExecutionPriority.LATE) {

    override val runsBefore = listOf(TransformSystem::class)

    private val riders = query(MountRiderComponent::class, Transform::class, nesting = Nesting.OUTERMOST)

    private val rotation = Quaternionf()
    private val euler = Vector3f()
    private val position = Vector3f()

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        riders.forEach { go ->
            val mountRider = go.getComponent<MountRiderComponent>()?.takeIf { it.enabled && (it.mounted || it.carried) } ?: return@forEach
            val mount = findMountObject(scene, mountRider.mountTargetName, go) ?: return@forEach
            if (!mountRider.mounted) {
                MountCarry.handPose(go, mountRider, position, rotation)
            } else {
                heading(go.worldPosition, go.worldRotation, mountRider.mountOffset)
                flick(mountRider.mountSpin, mountRider.mountFlickOffset, mountRider.mountFlickRotation)
            }
            mount.setWorldPose(position, rotation)
        }
    }

    /** A flick ([flickOffset] in the heading frame, [flickRotation] in the mount's frame) sits under the spin. */
    fun follow(
        rider: Transform,
        mount: Transform,
        offset: Vector3f,
        spin: Quaternionf? = null,
        flickOffset: Vector3f? = null,
        flickRotation: Quaternionf? = null,
    ) {
        val r = rider.rotation
        val riderRotation = Quaternionf().rotationXYZ(r.x.toRadiansF(), r.y.toRadiansF(), r.z.toRadiansF())
        heading(rider.translation, riderRotation, offset)
        flick(spin, flickOffset, flickRotation)
        mount.translation.set(position)
        MotionMath.eulerXYZ(rotation, euler)
        mount.rotation.set(euler.x.toDegreesF(), euler.y.toDegreesF(), euler.z.toDegreesF())
    }

    private fun heading(riderPosition: Vector3f, riderRotation: Quaternionf, offset: Vector3f) {
        val yaw = MotionMath.yawOfRotation(riderRotation)
        MountMath.mountPosition(riderPosition, yaw, offset, position)
        rotation.rotationY(yaw)
    }

    private fun flick(spin: Quaternionf?, flickOffset: Vector3f?, flickRotation: Quaternionf?) {
        flickOffset?.let { position.add(rotation.transform(Vector3f(it))) }
        flickRotation?.let { rotation.mul(it) }
        spin?.let { rotation.mul(it) }
    }
}
