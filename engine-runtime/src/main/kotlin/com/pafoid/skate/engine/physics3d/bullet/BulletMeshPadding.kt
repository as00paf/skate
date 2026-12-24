package com.pafoid.skate.engine.physics3d.bullet

import com.jme3.bullet.collision.ManifoldPoints
import com.jme3.bullet.collision.PhysicsCollisionObject
import com.jme3.bullet.collision.PhysicsSweepTestResult
import com.jme3.bullet.collision.shapes.BoxCollisionShape
import com.jme3.bullet.collision.shapes.CollisionShape
import com.jme3.bullet.collision.shapes.CompoundCollisionShape
import com.jme3.bullet.collision.shapes.CylinderCollisionShape
import com.jme3.bullet.collision.shapes.MeshCollisionShape
import com.jme3.bullet.collision.shapes.infos.IndexedMesh
import com.jme3.bullet.objects.PhysicsRigidBody
import kotlin.math.abs
import com.jme3.math.Vector3f as JmeVector3f

/** A shape of triangle meshes only, whose contacts [BulletMeshPadding] moves from the padding onto the triangles. */
internal interface PaddedMesh

internal class PaddedMeshShape(mesh: IndexedMesh) : MeshCollisionShape(true, mesh), PaddedMesh

internal class PaddedMeshCompound : CompoundCollisionShape(), PaddedMesh

/**
 * Bullet pads a mesh by its margin, so bodies float above it. A mesh has no inside to push a body out of, so a smaller
 * margin lets more of them through. The margin stays, for finding contacts early, and the solver is given the distance
 * to the triangles instead.
 */
internal class BulletMeshPadding {
    private val velocity = JmeVector3f()
    private val normal = JmeVector3f()
    private val halfExtents = JmeVector3f()
    private val scale = JmeVector3f()

    /** Bullet measures the distance afresh before each call, so the correction never adds up. */
    fun correct(a: PhysicsCollisionObject, b: PhysicsCollisionObject, pointId: Long) {
        val other = when {
            a.collisionShape is PaddedMesh -> b
            b.collisionShape is PaddedMesh -> a
            else -> return
        }
        if (isThin(other.collisionShape) || isBouncing(other, pointId)) return
        ManifoldPoints.setDistance1(pointId, ManifoldPoints.getDistance1(pointId) + CORRECTION)
    }

    /** On the triangles, the middle of a thin plate is so close to them that the next push can take it through. */
    private fun isThin(shape: CollisionShape): Boolean {
        when (shape) {
            is BoxCollisionShape -> shape.getHalfExtents(halfExtents)
            is CylinderCollisionShape -> shape.getHalfExtents(halfExtents)
            else -> return false
        }
        shape.getScale(scale)
        return minOf(halfExtents.x * scale.x, halfExtents.y * scale.y, halfExtents.z * scale.z) < THIN_HALF_EXTENT
    }

    /** Bullet takes the distance left to the surface off the bounce speed, which would kill bounces. */
    private fun isBouncing(other: PhysicsCollisionObject, pointId: Long): Boolean {
        val body = (other as? PhysicsRigidBody)?.takeIf { it.isDynamic }
        if (body == null || ManifoldPoints.getCombinedRestitution(pointId) <= 0f) return false
        ManifoldPoints.getNormalWorldOnB(pointId, normal)
        return abs(body.getLinearVelocity(velocity).dot(normal)) > BOUNCE_SPEED
    }

    /**
     * Runs [sweep], which fills [results], again without the padding of the meshes it hit: a sweep stops at the
     * padding, and may only have grazed it.
     */
    inline fun sweepUnpadded(results: MutableList<PhysicsSweepTestResult>, sweep: () -> Unit) {
        sweep()
        val meshes = results.mapNotNull { it.collisionObject.collisionShape.takeIf { shape -> shape is PaddedMesh } }
        if (meshes.isEmpty()) return
        meshes.forEach { setMargin(it, FIXED_MARGIN) }
        try {
            results.clear()
            sweep()
        } finally {
            meshes.forEach { setMargin(it, MESH_MARGIN) }
        }
    }

    fun setMargin(shape: CollisionShape, margin: Float) {
        if (shape is CompoundCollisionShape) {
            shape.listChildren().forEach { it.shape.margin = margin }
        } else {
            shape.margin = margin
        }
    }

    /** A distance Bullet reports between [a] and [b], from the triangles instead of the padding. */
    fun trueDistance(a: PhysicsCollisionObject, b: PhysicsCollisionObject, distance: Float): Float =
        if (a.collisionShape is PaddedMesh || b.collisionShape is PaddedMesh) distance + CORRECTION else distance

    companion object {
        /** Metres a static or kinematic shape may stand out from its geometry. */
        const val FIXED_MARGIN = 0.005f

        /** Bullet's default margin. */
        const val MESH_MARGIN = 0.04f

        private const val CORRECTION = MESH_MARGIN - FIXED_MARGIN
        private const val THIN_HALF_EXTENT = 0.02f

        /** Metres per second; slower impacts settle onto the mesh without a bounce. */
        private const val BOUNCE_SPEED = 1f
    }
}
