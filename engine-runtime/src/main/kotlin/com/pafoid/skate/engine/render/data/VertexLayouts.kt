package com.pafoid.skate.engine.render.data

import com.pafoid.skate.engine.render.rhi.AttributeType
import com.pafoid.skate.engine.render.rhi.VertexAttribute
import com.pafoid.skate.engine.render.rhi.VertexBinding
import com.pafoid.skate.engine.render.rhi.VertexLayoutDesc
import com.pafoid.skate.engine.utils.RenderConsts2D
import com.pafoid.skate.engine.utils.RenderConsts3D

/**
 * GL-free, so `VertexLayoutShaderTest` checks each layout against the `layout(location = N) in` declarations of the
 * shaders it feeds.
 */
object VertexLayouts {

    private fun batch(posType: AttributeType, stride: Int, offsets: IntArray) = VertexLayoutDesc(listOf(
        VertexBinding(stride, listOf(
            VertexAttribute(RenderConsts2D.POS_LOCATION, posType, offsets[0]),
            VertexAttribute(RenderConsts2D.COLOR_LOCATION, AttributeType.VEC4, offsets[1]),
            VertexAttribute(RenderConsts2D.TEX_COORDS_LOCATION, AttributeType.VEC2, offsets[2]),
            VertexAttribute(RenderConsts2D.TEX_ID_LOCATION, AttributeType.FLOAT, offsets[3]),
            VertexAttribute(RenderConsts2D.ENTITY_ID_LOCATION, AttributeType.FLOAT, offsets[4]),
        )),
    ))

    val BATCH_2D = batch(
        AttributeType.VEC2, RenderConsts2D.VERTEX_SIZE_BYTES,
        intArrayOf(RenderConsts2D.POS_OFFSET, RenderConsts2D.COLOR_OFFSET, RenderConsts2D.TEX_COORDS_OFFSET,
            RenderConsts2D.TEX_ID_OFFSET, RenderConsts2D.ENTITY_ID_OFFSET),
    )

    /**
     * The stride is [RenderConsts3D.VERTEX_SIZE_BYTES] although a vertex holds 11 floats: kept so the batch renders as
     * it always did.
     */
    val BATCH_3D = batch(
        AttributeType.VEC3, RenderConsts3D.VERTEX_SIZE_BYTES,
        intArrayOf(RenderConsts3D.POS_OFFSET, RenderConsts3D.COLOR_OFFSET, RenderConsts3D.TEX_COORDS_OFFSET,
            RenderConsts3D.TEX_ID_OFFSET, RenderConsts3D.ENTITY_ID_OFFSET),
    )

    val DEBUG = VertexLayoutDesc(listOf(
        VertexBinding(6 * Float.SIZE_BYTES, listOf(
            VertexAttribute(0, AttributeType.VEC3, 0),
            VertexAttribute(1, AttributeType.VEC3, 3 * Float.SIZE_BYTES),
        )),
    ))

    val FULLSCREEN_2D = VertexLayoutDesc(listOf(
        VertexBinding(2 * Float.SIZE_BYTES, listOf(VertexAttribute(0, AttributeType.VEC2, 0))),
    ))

    /** The shared grid (i, j, skirt) at 0, the chunk's stream (height, nx, nz, biome) at 1. */
    val TERRAIN = VertexLayoutDesc(listOf(
        VertexBinding(3 * Float.SIZE_BYTES, listOf(VertexAttribute(0, AttributeType.VEC3, 0))),
        VertexBinding(4 * Float.SIZE_BYTES, listOf(VertexAttribute(1, AttributeType.VEC4, 0))),
    ))

    /** y = 0 on the surface and -1 on skirts. */
    val WATER = VertexLayoutDesc(listOf(
        VertexBinding(3 * Float.SIZE_BYTES, listOf(VertexAttribute(0, AttributeType.VEC3, 0))),
    ))

    /**
     * A 3×4 world matrix as three `vec4` rows, then a params `vec4` (tint, random, wind phase, LOD fade). Locations
     * 10–13, after the mesh attributes 0–7, a spare 8 and the batch-picking id at 9 (`shader_3d_picking`).
     */
    const val INSTANCE_FLOATS = 16
    const val INSTANCE_FIRST_LOCATION = 10
    val INSTANCE_TRANSFORM = VertexBinding(INSTANCE_FLOATS * Float.SIZE_BYTES, List(4) { row ->
        VertexAttribute(INSTANCE_FIRST_LOCATION + row, AttributeType.VEC4, row * 4 * Float.SIZE_BYTES)
    }, perInstance = true)

    fun instanced(mesh: VertexLayoutDesc) = VertexLayoutDesc(mesh.bindings + INSTANCE_TRANSFORM)

    const val PARTICLE_FLOATS_PER_INSTANCE = 12

    val PARTICLES = VertexLayoutDesc(listOf(
        VertexBinding(2 * Float.SIZE_BYTES, listOf(VertexAttribute(0, AttributeType.VEC2, 0))),
        VertexBinding(PARTICLE_FLOATS_PER_INSTANCE * Float.SIZE_BYTES, listOf(
            VertexAttribute(1, AttributeType.VEC4, 0),
            VertexAttribute(2, AttributeType.VEC4, 4 * Float.SIZE_BYTES),
            VertexAttribute(3, AttributeType.VEC4, 8 * Float.SIZE_BYTES),
        ), perInstance = true),
    ))

    enum class MeshAttribute(val location: Int, val type: AttributeType) {
        POSITION(0, AttributeType.VEC3),
        UV(1, AttributeType.VEC2),
        NORMAL(2, AttributeType.VEC3),
        TANGENT(3, AttributeType.VEC3),
        COLOR(4, AttributeType.VEC4),
        UV1(5, AttributeType.VEC2),
        JOINTS(6, AttributeType.IVEC4),
        WEIGHTS(7, AttributeType.VEC4),
    }

    fun mesh(attributes: List<Pair<Int, AttributeType>>) = VertexLayoutDesc(attributes.map { (location, type) ->
        VertexBinding(type.components * 4, listOf(VertexAttribute(location, type, 0)))
    })
}
