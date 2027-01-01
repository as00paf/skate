package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.graph.MountPose
import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.MountMath
import com.pafoid.skate.engine.getComponent
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * Runs after physics has written the rider's interpolated pose for this frame, so the drawn board never trails the
 * rider by a physics step. The board leans with the ground it rolls on. A clip that moves the board itself wins over
 * the board's own flick and spin.
 */
class MountFollowSystem : System() {
    override val phase: SystemPhase get() = SystemPhase.LATE_UPDATE

    override val runsBefore = listOf(TransformSystem::class)

    private val riders = query(MountRiderComponent::class, Transform::class, nesting = Nesting.OUTERMOST)

    private val rotation = Quaternionf()
    private val riderRotation = Quaternionf()
    private val position = Vector3f()
    private val clip = MountPose()
    private val clipPosition = Vector3f()
    private val clipRotation = Quaternionf()
    private val level = Vector3f()

    override fun update(dt: Float) {
        riders.forEach { go ->
            val mountRider = go.getComponent<MountRiderComponent>()?.takeIf { it.enabled && (it.mounted || it.carried) } ?: return@forEach
            val mount = findMountObject(scene, mountRider.mountTargetName, go) ?: return@forEach
            if (!mountRider.mounted) {
                MountCarry.handPose(go, mountRider, position, rotation)
                mountRider.flight.towardHand(position, rotation)
            } else {
                val yaw = MotionMath.yawOfRotation(go.worldRotation)
                val pose = mountRider.tilt.pose(
                    go.worldPosition, yaw, mountRider.mountOffset, mountRider.hoverHeight, fixedStepAlpha,
                )
                position.set(pose.position)
                rotation.set(pose.rotation)
                lean(mountRider, go.worldPosition, yaw)
                mountRider.flight.underFeet(position, rotation, go.worldPosition, yaw)
                val byClip = go.getComponent<Animator>()?.mountPose(clip) ?: 0f
                rotation.transform(clip.position, clipPosition).add(position)
                rotation.mul(clip.rotation, clipRotation)
                flick(mountRider.mountSpin, mountRider.mountFlickOffset, mountRider.mountFlickRotation)
                if (byClip > 0f) towardClip(byClip)
            }
            mount.setWorldPose(position, rotation)
        }
    }

    private fun towardClip(share: Float) {
        position.lerp(clipPosition, share)
        if (share < 1f) MountPose.sameBoard(clipRotation, rotation, clipRotation)
        rotation.slerp(clipRotation, share)
    }

    private fun lean(rider: MountRiderComponent, feet: Vector3f, yaw: Float) {
        MountMath.mountPosition(feet, yaw, rider.mountOffset, level)
        rider.lean.translation(position).rotate(rotation).rotateY(-yaw).translate(level.negate())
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
        heading(rider.translation, riderRotation.set(rider.orientation), offset)
        flick(spin, flickOffset, flickRotation)
        mount.translation.set(position)
        mount.setOrientation(rotation)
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
