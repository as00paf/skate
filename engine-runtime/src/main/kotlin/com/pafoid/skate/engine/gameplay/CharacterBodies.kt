package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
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
 * A [CharacterBody3D]'s position is its feet; a [RigidBody3D]'s is its origin, the ground state's foot offset above
 * them. A native character (Jolt's `CharacterVirtual`) climbs steps and holds slopes itself, so gameplay's ground
 * following is skipped for it; on Bullet and Simple a character is a dynamic capsule and gameplay's ground handling applies.
 */
object CharacterBodies {

    fun of(go: GameObject): IPhysicsBody3D? =
        go.components.firstNotNullOfOrNull { it as? RigidBody3D }
            ?: go.components.firstNotNullOfOrNull { it as? CharacterBody3D }
            ?: go.components.firstNotNullOfOrNull { it as? IPhysicsBody3D }

    fun collisionMask(body: IPhysicsBody3D): Int = when (body) {
        is RigidBody3D -> body.collisionMask
        is CharacterBody3D -> body.effectiveCollisionMask()
        else -> ALL
    }

    /** Placing a body before it is in the world does nothing. */
    fun inWorld(body: IPhysicsBody3D): Boolean = when (body) {
        is RigidBody3D -> body.rawBody != null
        is CharacterBody3D -> body.rawCharacter != null
        else -> false
    }

    fun isNative(body: IPhysicsBody3D): Boolean =
        body is CharacterBody3D && body.rawCharacter.let { it != null && it !is RigidBodyCharacter }

    /** Zero while kinematic: libbulletjme asserts the body is dynamic when asked for its velocity. */
    fun velocity(body: IPhysicsBody3D): Vector3f =
        if (body is RigidBody3D && body.rawBody?.isKinematic == true) Vector3f() else body.linearVelocity

    fun feet(body: IPhysicsBody3D, footOffset: Float, out: Vector3f = Vector3f()): Vector3f {
        out.set(body.getWorldPosition())
        if (body !is CharacterBody3D) out.y -= footOffset
        return out
    }

    fun positionOf(go: GameObject): Vector3f {
        val body = of(go)?.takeIf { inWorld(it) }
        if (body != null) return feet(body, go.getComponent<GroundStateComponent>()?.footOffset ?: 0f)
        if (go.getComponent<Transform>() == null) return Vector3f()
        return go.worldPosition
    }

    /** Unit; +Z of its orientation. */
    fun facingOf(go: GameObject): Vector3f {
        val transform = go.getComponent<Transform>() ?: return Vector3f(0f, 0f, 1f)
        return if (go.parent == null || go.parent is Scene) {
            transform.orientation.transform(Vector3f(0f, 0f, 1f))
        } else {
            transform.worldMatrix.transformDirection(Vector3f(0f, 0f, 1f)).normalize()
        }
    }

    /** A kinematic body gets no velocity: it would move on from [position] by it in the next step. */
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
                body.linearVelocity = if (body.rawBody?.isKinematic == true) Vector3f() else Vector3f(velocity)
                if (stop) body.angularVelocity = Vector3f()
            }
            else -> Unit
        }
    }

    /** Walkable ground is standing, steeper ground grounded but not walkable; normal and slope are the character's. */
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
