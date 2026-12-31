package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.GameObject
import org.joml.Quaternionf
import org.joml.Vector3f

/** Systems take this rather than `IPhysics3D` so tests can hand them a fake. All queries ignore triggers. */
interface ScenePhysicsQueries {
    /** Closest hit along the segment, or null. */
    fun raycast(from: Vector3f, to: Vector3f, layerMask: Int = ALL_LAYERS, excludeBody: IPhysicsBody3D? = null): PhysicsHit?

    /** Every hit along the segment, nearest first. */
    fun raycastAll(from: Vector3f, to: Vector3f, layerMask: Int = ALL_LAYERS, excludeBody: IPhysicsBody3D? = null): List<PhysicsHit>

    /**
     * First hit of a convex [shape] (box, capsule, cylinder or hull) swept from [from] to [to]; the hit point is the
     * shape centre at impact.
     */
    fun shapeCast(
        shape: ColliderShape,
        from: Vector3f,
        to: Vector3f,
        layerMask: Int = ALL_LAYERS,
        excludeBody: IPhysicsBody3D? = null,
    ): PhysicsHit?

    /** Everything a [shapeCast] meets on its way, nearest first. */
    fun shapeCastAll(
        shape: ColliderShape,
        from: Vector3f,
        to: Vector3f,
        layerMask: Int = ALL_LAYERS,
        excludeBody: IPhysicsBody3D? = null,
    ): List<PhysicsHit> = listOfNotNull(shapeCast(shape, from, to, layerMask, excludeBody))

    /**
     * Scene objects inside or touching [shape] at [position]/[rotation], nearest first, each once however many of its
     * parts ([IPhysics3D.attachPart]) touch; skips object-less bodies. Not for meshes or heightfields.
     */
    fun overlap(
        shape: ColliderShape,
        position: Vector3f,
        rotation: Quaternionf = Quaternionf(),
        layerMask: Int = ALL_LAYERS,
        excludeBody: IPhysicsBody3D? = null,
    ): List<GameObject>

    companion object {
        fun of(physics: IPhysics3D): ScenePhysicsQueries = of { physics }

        /** The queries of whatever world [physics] returns at call time, so they follow a backend swap. */
        fun of(physics: () -> IPhysics3D): ScenePhysicsQueries = object : ScenePhysicsQueries {
            override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?) =
                physics().raycast(from, to, layerMask, excludeBody)

            override fun raycastAll(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?) =
                physics().raycastAll(from, to, layerMask, excludeBody)

            override fun shapeCast(shape: ColliderShape, from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?) =
                physics().shapeCast(shape, from, to, layerMask, excludeBody)

            override fun shapeCastAll(shape: ColliderShape, from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?) =
                physics().shapeCastAll(shape, from, to, layerMask, excludeBody)

            override fun overlap(shape: ColliderShape, position: Vector3f, rotation: Quaternionf, layerMask: Int, excludeBody: IPhysicsBody3D?) =
                physics().overlap(shape, position, rotation, layerMask, excludeBody)
        }

        /** An object counts at the nearest of its body and parts, whatever order the backend finds them in. */
        internal fun addNearest(found: MutableMap<GameObject, Vector3f>, go: GameObject, at: Vector3f, position: Vector3f) {
            val known = found[go]
            if (known == null || at.distanceSquared(position) < known.distanceSquared(position)) found[go] = at
        }

        internal fun nearestFirst(position: Vector3f, found: Map<GameObject, Vector3f>): List<GameObject> =
            found.entries.sortedBy { it.value.distanceSquared(position) }.map { it.key }

        internal fun requireQueryShape(shape: ColliderShape) = require(shape !is ColliderShape.TriangleMesh && shape !is ColliderShape.Heightfield) {
            "Overlap queries need a convex or compound shape, not ${shape::class.simpleName}"
        }
    }
}
