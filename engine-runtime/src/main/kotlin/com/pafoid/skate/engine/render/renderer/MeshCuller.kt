package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.render.lighting.ModelBounds
import org.joml.FrustumIntersection
import org.joml.Matrix4f
import org.joml.Vector3f

/**
 * Camera frustum test for whole meshes: the model's bounding sphere ([ModelBounds]) moved by its world matrix. A model
 * without bounds (no CPU vertices) and a skinned one (it animates out of its bind pose) always pass. Off ([enabled]
 * false) everything passes.
 */
class MeshCuller {
    var enabled = true

    /** Models rejected since the last [begin]. */
    var culled = 0
        private set

    private val frustum = FrustumIntersection()
    private val viewProjection = Matrix4f()
    private val center = Vector3f()

    fun begin(projection: Matrix4f, view: Matrix4f) {
        frustum.set(viewProjection.set(projection).mul(view))
        culled = 0
    }

    fun isVisible(model: `3dModel`?, world: Matrix4f, skinned: Boolean): Boolean {
        val bounds = if (!enabled || model == null || skinned) null else ModelBounds.of(model).takeIf { it.radius > 0f }
        val visible = bounds == null ||
            bounds.toWorld(world, center).let { frustum.testSphere(center.x, center.y, center.z, it) }
        if (!visible) culled++
        return visible
    }
}
