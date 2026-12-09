package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.CharacterGround
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.RigidBodyCharacter
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.acos

/**
 * A player's body for gameplay (GPL-60, PHY-19 §5.4): a [RigidBody3D] (the skater, props) or a [CharacterBody3D]
 * (walking characters). Gameplay systems take either through these helpers.
 *
 * - A [CharacterBody3D]'s position is its **feet**; a [RigidBody3D]'s is its origin (the ground state's foot offset
 *   above the feet).
 * - A **native** character (Jolt's `CharacterVirtual`) climbs steps, holds slopes and sticks to the floor itself, so
 *   gameplay's ground following is skipped and its ground comes from the character. On Bullet and Simple a character
 *   is a dynamic capsule ([RigidBodyCharacter]) and gameplay's ground handling still applies.
 */
object CharacterBodies {

    /** [go]'s physics body: its [RigidBody3D], else its [CharacterBody3D], else any other [IPhysicsBody3D]. */
    fun of(go: GameObject): IPhysicsBody3D? =
        go.components.firstNotNullOfOrNull { it as? RigidBody3D }
            ?: go.components.firstNotNullOfOrNull { it as? CharacterBody3D }
            ?: go.components.firstNotNullOfOrNull { it as? IPhysicsBody3D }

    /** The layers [body] collides with: what its ground probes may hit. */
    fun collisionMask(body: IPhysicsBody3D): Int = when (body) {
        is RigidBody3D -> body.collisionMask
        is CharacterBody3D -> body.effectiveCollisionMask()
        else -> ALL
    }

    /** True once the physics world holds [body] (before that, placing it does nothing). */
    fun inWorld(body: IPhysicsBody3D): Boolean = when (body) {
        is RigidBody3D -> body.rawBody != null
        is CharacterBody3D -> body.rawCharacter != null
        else -> false
    }

    /** True for a character the backend simulates itself (steps, slopes, floor sticking): Jolt's. */
    fun isNative(body: IPhysicsBody3D): Boolean =
        body is CharacterBody3D && body.rawCharacter.let { it != null && it !is RigidBodyCharacter }

    /**
     * [body]'s velocity, zero while it is a kinematic rigid body (placed by a move, GPL-72): Bullet reports no velocity
     * for one (libbulletjme asserts the body is dynamic).
     */
    fun velocity(body: IPhysicsBody3D): Vector3f =
        if (body is RigidBody3D && body.rawBody?.isKinematic == true) Vector3f() else body.linearVelocity

    /** The feet of [body]: a character's position, or a rigid body's origin minus [footOffset]. */
    fun feet(body: IPhysicsBody3D, footOffset: Float, out: Vector3f = Vector3f()): Vector3f {
        out.set(body.getWorldPosition())
        if (body !is CharacterBody3D) out.y -= footOffset
        return out
    }

    /** Feet of [go]'s body when it has one in the world, else its transform's world position. */
    fun positionOf(go: GameObject): Vector3f {
        val body = of(go)?.takeIf { inWorld(it) }
        if (body != null) return feet(body, go.getComponent<GroundStateComponent>()?.footOffset ?: 0f)
        val transform = go.getComponent<Transform>() ?: return Vector3f()
        // A top-level object's translation is its world position now; the world matrix waits for TransformSystem.
        return if (go.parent == null || go.parent is Scene) Vector3f(transform.translation) else transform.worldMatrix.getTranslation(Vector3f())
    }

    /**
     * Moves [body] so its position (feet for a character, origin for a rigid body) is [position], facing [rotation],
     * moving at [velocity]; [stop] also clears its spin.
     */
    fun place(body: IPhysicsBody3D, position: Vector3f, rotation: Quaternionf?, velocity: Vector3f, stop: Boolean = false) {
        when (body) {
            is CharacterBody3D -> {
                val handle = body.rawCharacter ?: return
                handle.setPose(Vector3f(position), rotation ?: handle.getRotation(Quaternionf()), stop)
                handle.linearVelocity = Vector3f(velocity)
            }
            is RigidBody3D -> {
                body.rawBody?.setLocation(Vector3f(position))
                rotation?.let(body::setRotation)
                body.linearVelocity = Vector3f(velocity)
                if (stop) body.angularVelocity = Vector3f()
            }
            else -> Unit
        }
    }

    /**
     * The ground a native character reports, over what gameplay's probe found ([probed], kept for the distance, foot
     * IK and steps): walkable ground is standing, steeper ground is grounded but not walkable, and in the air or
     * unsupported it is not grounded. The normal and slope are the character's.
     */
    fun nativeGround(probed: GroundInfo, state: CharacterGround, normal: Vector3f): GroundInfo {
        val n = if (normal.lengthSquared() > 1e-8f) Vector3f(normal).normalize() else Vector3f(WORLD_UP)
        val touching = state == CharacterGround.ON_GROUND || state == CharacterGround.ON_STEEP_GROUND
        return probed.copy(
            found = probed.found || touching,
            distance = if (touching && !probed.found) 0f else probed.distance,
            normal = n,
            slopeDeg = Math.toDegrees(acos(n.y.coerceIn(-1f, 1f)).toDouble()).toFloat(),
            grounded = touching,
            walkable = state == CharacterGround.ON_GROUND,
        )
    }

    private const val ALL = -1
}
