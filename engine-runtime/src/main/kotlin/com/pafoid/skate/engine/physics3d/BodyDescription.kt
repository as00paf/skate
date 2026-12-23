package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Collider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.getComponent
import org.joml.Quaternionf
import org.joml.Vector3f

/** One collider's [shape], placed at [offset] in the body's local frame. */
data class ShapePart(val shape: ColliderShape, val offset: Vector3f)

/** How a body moves. [centerOfMass] is in body space, in metres and unscaled; zero leaves it to the backend. */
class BodyMotion(val type: BodyType, val mass: Float, val centerOfMass: Vector3f = Vector3f())

/** How a body responds to contacts and slows down. */
class BodyMaterial(
    val friction: Float = 0f,
    val restitution: Float = 0f,
    val linearDamping: Float = 0f,
    val angularDamping: Float = 0f,
)

/** What a body touches: its layer bits, the layers it collides with, and whether it only reports overlaps. */
class BodyCollision(val layer: Int, val mask: Int, val isTrigger: Boolean = false)

/**
 * Every backend builds its native body from this, so mass, motion type, shapes, layers and CCD follow the same rules
 * everywhere. A static-only collider (triangle mesh) forces [BodyType.Static]; empty [parts] means a unit box; an
 * object whose colliders all failed to load gets no body ([of] returns null).
 */
class BodyDescription(
    val motion: BodyMotion,
    val parts: List<ShapePart>,
    val filter: BodyCollision,
    val pose: WorldPose = WorldPose(),
    val material: BodyMaterial = BodyMaterial(),
    val ccdRadius: Float? = null,
) {
    val motionType: BodyType get() = motion.type
    val mass: Float get() = motion.mass
    val centerOfMass: Vector3f get() = motion.centerOfMass
    val position: Vector3f get() = pose.position
    val rotation: Quaternionf get() = pose.rotation
    val scale: Vector3f get() = pose.scale
    val friction: Float get() = material.friction
    val restitution: Float get() = material.restitution
    val linearDamping: Float get() = material.linearDamping
    val angularDamping: Float get() = material.angularDamping
    val collisionLayer: Int get() = filter.layer
    val collisionMask: Int get() = filter.mask
    val isTrigger: Boolean get() = filter.isTrigger

    /** True when the body is a single collider with no offset, so backends can use its shape without a compound. */
    val isSingleCentredShape: Boolean get() = parts.size == 1 && parts[0].offset.lengthSquared() == 0f

    companion object {
        /** Describes [go]'s body, or returns null when it has no [RigidBody3D] or none of its colliders is available. */
        fun of(go: GameObject): BodyDescription? {
            val rb = go.getComponent<RigidBody3D>() ?: return null
            val colliders = go.components.filterIsInstance<Collider3D>()
            val pose = WorldPose.of(go)
            val staticOnly = colliders.any { it.staticOnly }
            val motionType = when {
                rb.bodyType == BodyType.Static || staticOnly -> BodyType.Static
                rb.bodyType == BodyType.Kinematic -> BodyType.Kinematic
                rb.mass <= 0f -> BodyType.Static
                else -> BodyType.Dynamic
            }
            val parts = parts(colliders)
            if (colliders.isNotEmpty() && parts.isEmpty()) return null
            val center = if (motionType == BodyType.Dynamic) Vector3f(rb.centerOfMass) else Vector3f()
            val swept = rb.useCCD && motionType != BodyType.Static
            return BodyDescription(
                BodyMotion(motionType, if (motionType == BodyType.Static) 0f else rb.mass, center),
                parts,
                BodyCollision(rb.collisionLayer, rb.effectiveCollisionMask(), rb.isTrigger),
                pose,
                BodyMaterial(rb.friction, rb.restitution, rb.linearDamping, rb.angularDamping),
                if (swept) ccdRadius(parts.map { it.shape }, pose.scale) else null,
            )
        }

        /** One [ShapePart] per available collider, in order (see [Collider3D.toShapeOrNull]). */
        fun parts(colliders: List<Collider3D>): List<ShapePart> =
            colliders.mapNotNull { c -> c.toShapeOrNull()?.let { ShapePart(it, Vector3f(c.offset)) } }

        /**
         * A swept sphere this size cannot skip geometry thinner than the body. Hulls and meshes use 0.1 m; at least 1
         * cm.
         */
        fun ccdRadius(shapes: List<ColliderShape>, scale: Vector3f): Float {
            val smallest = shapes.minOfOrNull { shape ->
                when (shape) {
                    is ColliderShape.Box ->
                        minOf(shape.halfExtents.x * scale.x, shape.halfExtents.y * scale.y, shape.halfExtents.z * scale.z)
                    is ColliderShape.Capsule -> shape.radius * minOf(scale.x, scale.z)
                    is ColliderShape.Cylinder -> minOf(shape.radius * minOf(scale.x, scale.z), shape.height / 2f * scale.y)
                    is ColliderShape.ConvexHull, is ColliderShape.CompoundHull, is ColliderShape.TriangleMesh,
                    is ColliderShape.Heightfield -> 0.1f
                }
            } ?: 0.1f
            return (smallest * 0.5f).coerceAtLeast(0.01f)
        }
    }
}
