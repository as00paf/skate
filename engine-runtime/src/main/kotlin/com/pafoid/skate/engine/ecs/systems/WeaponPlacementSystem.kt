package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.hold.ArmsOnly
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.HeldWeaponComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponPoseComponent
import com.pafoid.skate.engine.gameplay.appearance.SocketMath
import com.pafoid.skate.engine.gameplay.combat.isCorpse
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * Puts the weapon models where the solved arms hold them, and first-person arms in front of their camera once it has
 * its view of this frame. A zoom flattens those arms by the same factor, so aiming brings the target closer and not
 * the gun.
 */
class WeaponPlacementSystem(private val activeCamera: () -> CameraComponent?) : System() {
    override val phase: SystemPhase get() = SystemPhase.LATE_UPDATE
    override val runsAfter = listOf(CameraCycleSystem::class)
    override val runsBefore = listOf(TransformSystem::class)

    private val posed = query(WeaponPoseComponent::class, SkeletonComponent::class, Transform::class)
    private val cameras = query(FirstPersonCameraComponent::class, CameraComponent::class, Transform::class)
    private val position = Vector3f()
    private val rotation = Quaternionf()
    private val scale = Vector3f()

    override fun update(dt: Float) {
        posed.forEach { go ->
            val pose = go.getComponent<WeaponPoseComponent>()?.takeIf { it.enabled } ?: return@forEach
            val skeleton = go.getComponent<SkeletonComponent>() ?: return@forEach
            val character = characterOf(go)
            val dead = isCorpse(character)
            if (pose.firstPerson) {
                val camera = if (dead) null else cameraOf(character)
                go.isVisible = camera != null
                if (camera != null) face(go, camera.requireComponent(), pose, character)
                ArmsOnly.hideRest(skeleton)
            }
            if (dead) pose.hold.followHand(skeleton.pose.skeleton, skeleton.pose.globalTransforms)
            go.children.forEach { child -> place(child, pose, carried = dead || pose.hold.weight > 0f) }
        }
    }

    private fun place(child: GameObject, pose: WeaponPoseComponent, carried: Boolean) {
        if (child.getComponent<HeldWeaponComponent>() == null) return
        child.isVisible = carried && child === pose.inHand && pose.motion.objectShown
        val transform = child.getComponent<Transform>()?.takeIf { child.isVisible } ?: return
        SocketMath.decompose(pose.hold.placed, position, rotation, scale)
        transform.translation.set(position)
        transform.setOrientation(rotation)
    }

    private fun cameraOf(character: GameObject): GameObject? {
        val active = activeCamera()
        return cameras.entities.firstOrNull {
            it.getComponent<FirstPersonCameraComponent>()?.targetName == character.name &&
                it.getComponent<CameraComponent>() === active
        }
    }

    /** A camera's orientation turns the world into its view, so where it looks is the inverse, along -Z. */
    private fun face(go: GameObject, view: Transform, pose: WeaponPoseComponent, character: GameObject) {
        val skeleton = go.getComponent<SkeletonComponent>()?.pose?.skeleton ?: return
        val eye = pose.hold.restEye(skeleton) ?: return
        val look = Quaternionf(view.orientation).conjugate().rotateY(Math.PI.toFloat())
        val flat = 1f / (character.getComponent<PlayerController>()?.sights?.zoom ?: 1f)
        val transform = go.requireComponent<Transform>()
        transform.scale.set(flat, flat, 1f)
        val at = Vector3f(view.translation).sub(look.transform(eye.mul(transform.scale)))
        go.setWorldPose(at, look)
    }
}
