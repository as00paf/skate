package com.pafoid.skate.engine.physics3d.bullet

import com.jme3.bullet.collision.ManifoldPoints
import com.jme3.bullet.collision.PhysicsCollisionObject
import com.jme3.bullet.collision.PhysicsSweepTestResult
import com.jme3.bullet.collision.shapes.BoxCollisionShape
import com.jme3.bullet.collision.shapes.CapsuleCollisionShape
import com.jme3.bullet.collision.shapes.CollisionShape
import com.jme3.bullet.collision.shapes.CompoundCollisionShape
import com.jme3.bullet.collision.shapes.CylinderCollisionShape
import com.jme3.bullet.collision.shapes.HeightfieldCollisionShape
import com.jme3.bullet.collision.shapes.MeshCollisionShape
import com.jme3.bullet.collision.shapes.infos.IndexedMesh
import com.jme3.bullet.objects.PhysicsRigidBody
import kotlin.math.abs
import com.jme3.math.Vector3f as JmeVector3f

/**
 * A shape of triangle meshes or a heightfield only, whose contacts [BulletMeshPadding] moves from the padding onto the
 * triangles.
 */
internal interface PaddedMesh {
    /** Bodies thinner than twice this keep the padding: without it more of them fall through. */
    val thinHalfExtent: Float
}

internal class PaddedMeshShape(mesh: IndexedMesh) : MeshCollisionShape(true, mesh), PaddedMesh {
    override val thinHalfExtent get() = MESH_THIN_HALF_EXTENT
}

internal class PaddedMeshCompound : CompoundCollisionShape(1), PaddedMesh {
    override val thinHalfExtent get() = MESH_THIN_HALF_EXTENT
}

internal class PaddedHeightfield(field: HeightfieldCollisionShape, offset: JmeVector3f) :
    CompoundCollisionShape(1),
    PaddedMesh {
    override val thinHalfExtent get() = TERRAIN_THIN_HALF_EXTENT

    init {
        addChildShape(field, offset)
    }
}

/**
 * Bullet pads a mesh or heightfield by its margin, so bodies float above it. Neither has an inside to push a body out
 * of, so a smaller margin lets more of them through. The margin stays, for finding contacts early, and the solver is
 * given the distance to the triangles instead.
 */
internal class BulletMeshPadding {
    private val velocity = JmeVector3f()
    private val normal = JmeVector3f()
    private val halfExtents = JmeVector3f()
    private val scale = JmeVector3f()

    /** Bullet measures the distance afresh before each call, so the correction never adds up. */
    fun correct(a: PhysicsCollisionObject, b: PhysicsCollisionObject, pointId: Long) {
        val aIsMesh = a.collisionShape is PaddedMesh
        val mesh = (if (aIsMesh) a else b).collisionShape as? PaddedMesh ?: return
        val other = if (aIsMesh) b else a
        val speed = approachSpeed(other, pointId)
        val bouncing = speed > BOUNCE_SPEED && ManifoldPoints.getCombinedRestitution(pointId) > 0f
        if (bouncing || isThin(other.collisionShape, mesh.thinHalfExtent)) return
        val arriving = speed > SETTLE_SPEED && speed > HEAD_ON * velocity.length()
        ManifoldPoints.setDistance1(pointId, solverDistance(ManifoldPoints.getDistance1(pointId), arriving))
    }

    /**
     * A body arriving fast stops inside the padding and settles from there, and one deep below the triangles is pushed
     * out as hard as the padding would: with the plain distance more bodies fall through. A body that rolls or slides
     * is not [arriving]: it meets the edges ahead of it at a slant, and stopping it there would throw it up.
     */
    private fun solverDistance(padded: Float, arriving: Boolean): Float {
        val real = padded + CORRECTION
        return when {
            real <= -REST_DEPTH -> maxOf(padded, real + PUSH_OUT * (real + REST_DEPTH))
            arriving -> maxOf(padded, 0f)
            else -> real
        }
    }

    /** On the triangles, the middle of a thin body is so close to them that the next push can take it through. */
    private fun isThin(shape: CollisionShape, limit: Float): Boolean = when (shape) {
        is BoxCollisionShape -> smallest(shape.getHalfExtents(halfExtents), shape) < limit
        is CylinderCollisionShape -> smallest(shape.getHalfExtents(halfExtents), shape) < limit
        is CapsuleCollisionShape -> shape.height > shape.radius && shape.radius * shape.getScale(scale).x < limit
        is CompoundCollisionShape -> shape.listChildren().all { isThin(it.shape, limit) }
        else -> false
    }

    private fun smallest(extents: JmeVector3f, shape: CollisionShape): Float {
        shape.getScale(scale)
        return minOf(extents.x * scale.x, extents.y * scale.y, extents.z * scale.z)
    }

    /**
     * Along the contact normal, either way: Bullet does not say which body the normal points to. Leaves the velocity of
     * a dynamic body in [velocity].
     */
    private fun approachSpeed(other: PhysicsCollisionObject, pointId: Long): Float {
        val body = (other as? PhysicsRigidBody)?.takeIf { it.isDynamic } ?: return 0f
        ManifoldPoints.getNormalWorldOnB(pointId, normal)
        return abs(body.getLinearVelocity(velocity).dot(normal))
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

        /**
         * Metres per second; slower impacts settle onto the surface without a bounce. Bullet takes the distance left
         * to the surface off the bounce speed, which would kill faster ones.
         */
        private const val BOUNCE_SPEED = 1f

        /** Metres per second; slower bodies move from the padding onto the triangles. */
        private const val SETTLE_SPEED = 0.5f

        /** Share of its speed a body arriving on the surface has along the normal. */
        private const val HEAD_ON = 0.8f

        /** Metres a body at rest may dip below the triangles: a harder push there would keep it moving. */
        private const val REST_DEPTH = 0.01f

        /** How much more each metre below [REST_DEPTH] counts, up to the depth in the padding. */
        private const val PUSH_OUT = 2f
    }
}

private const val MESH_THIN_HALF_EXTENT = 0.02f
private const val TERRAIN_THIN_HALF_EXTENT = 0.08f
