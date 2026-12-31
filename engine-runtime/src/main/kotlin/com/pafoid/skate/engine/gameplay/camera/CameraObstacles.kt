package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.ClimbableComponent
import com.pafoid.skate.engine.ecs.components.Collider3D
import com.pafoid.skate.engine.ecs.components.CylinderCollider3D
import com.pafoid.skate.engine.ecs.systems.CameraProbe
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.physics3d.WorldPose
import org.joml.Vector3f

/**
 * What stands between a followed object and its camera: a wall does, a bar ([CameraBars]) does not. Monkey bars are in
 * between: the camera ducks under them, but they never pull it in.
 */
class CameraObstacles(private val queries: ScenePhysicsQueries) : CameraProbe {

    override fun cast(from: Vector3f, to: Vector3f, radius: Float, exclude: IPhysicsBody3D?): Float? =
        nearest(from, to, radius, exclude, CameraBars::isThin)

    override fun arm(from: Vector3f, to: Vector3f, radius: Float, exclude: IPhysicsBody3D?): Float? =
        nearest(from, to, radius, exclude) { CameraBars.isThin(it) || CameraBars.isMonkeyBars(it) }

    private inline fun nearest(
        from: Vector3f, to: Vector3f, radius: Float, exclude: IPhysicsBody3D?, seenPast: (GameObject) -> Boolean,
    ): Float? = queries.shapeCastAll(ColliderShape.Capsule(radius, SPHERE_HEIGHT, 1), from, to, excludeBody = exclude)
        .firstOrNull { hit -> hit.gameObject?.let(seenPast) != true }?.fraction

    private companion object {
        /** Not every backend has a sphere shape. */
        const val SPHERE_HEIGHT = 1e-3f
    }
}

object CameraBars {
    /** Metres across: a rail, a pole or a lamp post hides next to nothing. */
    private const val MAX_THICKNESS = 0.2f

    fun isMonkeyBars(go: GameObject): Boolean = kindOf(go) == ClimbKind.BARS

    fun isThin(go: GameObject): Boolean {
        val kind = kindOf(go)
        return kind == ClimbKind.SWING || kind == ClimbKind.POLE || (kind == null && hasThinColliders(go))
    }

    private fun kindOf(go: GameObject): ClimbKind? =
        go.getComponent<ClimbableComponent>()?.takeIf { it.enabled }?.kind

    private fun hasThinColliders(go: GameObject): Boolean {
        val colliders = go.components.filterIsInstance<Collider3D>()
        if (colliders.isEmpty()) return false
        val scale = WorldPose.of(go).scale
        return colliders.all { collider -> sizeOf(collider)?.let { isThin(it.mul(scale)) } == true }
    }

    private fun isThin(size: Vector3f): Boolean = (0..2).count { size[it] <= MAX_THICKNESS } >= 2

    private fun sizeOf(collider: Collider3D): Vector3f? = when (collider) {
        is BoxCollider3D -> Vector3f(collider.halfExtents).mul(2f)
        is CapsuleCollider3D -> round(collider.radius, collider.height + 2f * collider.radius, collider.axis)
        is CylinderCollider3D -> round(collider.radius, collider.height, collider.axis)
        else -> null
    }

    private fun round(radius: Float, length: Float, axis: Int): Vector3f =
        Vector3f(2f * radius).setComponent(axis.coerceIn(0, 2), length)
}
