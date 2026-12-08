package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.physics3d.destruction.DEBRIS_LAYER
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.toRadiansF
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.max

/**
 * Backend-neutral description of the character a GameObject's [CharacterBody3D] asks for (PHY-19e), like
 * [BodyDescription] for rigid bodies. [position] is the feet (the object's world position); the capsules stand on it.
 */
class CharacterDescription(
    val radius: Float,
    val height: Float,
    val crouchHeight: Float,
    val mass: Float,
    /** Radians. */
    val maxSlopeAngle: Float,
    val stepHeight: Float,
    val maxStrength: Float,
    val collisionLayer: Int,
    val collisionMask: Int,
    val position: Vector3f,
    val rotation: Quaternionf,
) {
    /** The standing (or [crouch]ing) capsule, along Y, centred on its own origin. */
    fun capsule(crouch: Boolean = false) = ColliderShape.Capsule(radius, if (crouch) crouchHeight else height, Y_AXIS)

    /** Height of the capsule's centre above the feet. */
    fun centerHeight(crouch: Boolean = false) = (if (crouch) crouchHeight else height) / 2f + radius

    companion object {
        private const val Y_AXIS = 1

        /** Describes [go]'s character, or null when it has no [CharacterBody3D]. */
        fun of(go: GameObject): CharacterDescription? {
            val c = go.getComponent<CharacterBody3D>() ?: return null
            val pose = WorldPose.of(go)
            val height = max(0f, c.height)
            return CharacterDescription(
                radius = max(MIN_RADIUS, c.radius),
                height = height,
                crouchHeight = c.crouchHeight.coerceIn(0f, height),
                mass = max(MIN_MASS, c.mass),
                maxSlopeAngle = c.maxSlopeAngle.coerceIn(0f, 89f).toRadiansF(),
                stepHeight = max(0f, c.stepHeight),
                maxStrength = max(0f, c.maxStrength),
                collisionLayer = c.collisionLayer,
                // Loose debris never trips a character (PHY-29 §7.3); remains and opted-in debris use the default layer
                collisionMask = c.effectiveCollisionMask() and DEBRIS_LAYER.inv(),
                position = Vector3f(pose.position),
                // Characters stand upright: only the yaw of the object is kept
                rotation = yawOnly(pose.rotation),
            )
        }

        /** [rotation] reduced to its turn about world up. */
        fun yawOnly(rotation: Quaternionf): Quaternionf {
            val forward = Vector3f(0f, 0f, 1f).rotate(rotation)
            if (forward.x * forward.x + forward.z * forward.z < 1e-8f) return Quaternionf()
            return Quaternionf().rotationY(kotlin.math.atan2(forward.x, forward.z))
        }

        private const val MIN_RADIUS = 0.05f
        private const val MIN_MASS = 1f
    }
}
