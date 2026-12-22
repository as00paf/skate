package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.render.VAOLoader

/**
 * The quad that covers the whole target in clip space (-1..1, z 0), UV 0..1 with (0, 0) at the bottom left, facing +Z,
 * two triangles. Full-screen passes (post-processing, the selection outline, the splash) draw it; each loads its own
 * and deletes it with [VAOLoader.deleteVAO] when it is destroyed.
 */
object FullscreenQuad {
    /** Uploads a new quad through [vaoLoader]; the caller owns it. */
    fun load(vaoLoader: VAOLoader): MeshPart = vaoLoader.loadToVAO(
        positions = floatArrayOf(
            -1f, -1f, 0f,
            1f, -1f, 0f,
            1f, 1f, 0f,
            -1f, 1f, 0f,
        ),
        textureCoords = floatArrayOf(
            0f, 0f,
            1f, 0f,
            1f, 1f,
            0f, 1f,
        ),
        normals = floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f),
        indices = intArrayOf(0, 1, 2, 2, 3, 0),
    )
}
