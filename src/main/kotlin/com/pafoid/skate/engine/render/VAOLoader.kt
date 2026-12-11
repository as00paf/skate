package com.pafoid.skate.engine.render

import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.render.data.VertexLayouts
import com.pafoid.skate.engine.render.rhi.AttributeType
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.RhiBuffer
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import com.pafoid.skate.engine.render.rhi.RhiVertexLayout
import org.joml.Matrix4f

/**
 * One tightly packed buffer per attribute ([VertexLayouts.MeshAttribute] locations). [MeshPart.vaoId] is the loader's
 * id of the mesh (positive, never reused): draw sorting and [deleteVAO] use it. Call [cleanUp] or [deleteVAO], or GPU
 * memory leaks.
 */
class VAOLoader(private val device: () -> RhiDevice = RhiContext::require) {

    private class GpuMeshBuffers(
        val input: RhiVertexInput,
        val attributes: List<Pair<Int, AttributeType>>,
        val vertexBuffers: List<RhiBuffer>,
        val indices: RhiBuffer?,
    ) {
        /** By instance buffer. */
        val instanced = java.util.IdentityHashMap<RhiBuffer, RhiVertexInput>()
    }

    private val meshes = LinkedHashMap<Int, GpuMeshBuffers>()
    private var nextId = 1
    private val layouts = HashMap<List<Pair<Int, AttributeType>>, RhiVertexLayout>()
    private val instancedLayouts = HashMap<List<Pair<Int, AttributeType>>, RhiVertexLayout>()

    /**
     * Cached per (part, buffer); released with the mesh or by [releaseInstanced]. Null when [part] was not uploaded by
     * this loader.
     */
    fun instancedInput(part: MeshPart, instanceBuffer: RhiBuffer): RhiVertexInput? {
        val mesh = meshes[part.vaoId] ?: return null
        mesh.instanced[instanceBuffer]?.let { return it }
        val d = device()
        val layout = instancedLayouts.getOrPut(mesh.attributes) { d.createVertexLayout(VertexLayouts.instanced(VertexLayouts.mesh(mesh.attributes))) }
        return d.createVertexInput(layout, mesh.vertexBuffers + instanceBuffer, mesh.indices).also { mesh.instanced[instanceBuffer] = it }
    }

    /** The batch owning [instanceBuffer] is going away. */
    fun releaseInstanced(instanceBuffer: RhiBuffer) {
        for (mesh in meshes.values) mesh.instanced.remove(instanceBuffer)?.close()
    }

    /** Empty [indices] draws non-indexed. [joints] are integer attributes, 4 per vertex. */
    fun loadToVAO(
        positions: FloatArray,
        textureCoords: FloatArray,
        normals: FloatArray,
        indices: IntArray,
        rawVertices: FloatArray = floatArrayOf(),
        tangents: FloatArray = floatArrayOf(),
        colors: FloatArray = floatArrayOf(),
        textureCoords1: FloatArray = floatArrayOf(),
        joints: IntArray = intArrayOf(),
        weights: FloatArray = floatArrayOf(),
        material: Material = Material(),
        inverseBindMatrices: List<Matrix4f> = emptyList(),
    ): MeshPart {
        val d = device()
        val attributes = ArrayList<Pair<Int, AttributeType>>(8)
        val buffers = ArrayList<RhiBuffer>(9)
        fun add(attribute: VertexLayouts.MeshAttribute, data: FloatArray) {
            attributes += attribute.location to attribute.type
            buffers += d.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, data)
        }
        val indexBuffer = if (indices.isNotEmpty()) d.createBuffer(BufferUsage.INDEX, BufferUpdate.STATIC, indices) else null
        add(VertexLayouts.MeshAttribute.POSITION, positions)
        add(VertexLayouts.MeshAttribute.UV, textureCoords)
        add(VertexLayouts.MeshAttribute.NORMAL, normals)
        if (tangents.isNotEmpty()) add(VertexLayouts.MeshAttribute.TANGENT, tangents)
        if (colors.isNotEmpty()) add(VertexLayouts.MeshAttribute.COLOR, colors)
        if (textureCoords1.isNotEmpty()) add(VertexLayouts.MeshAttribute.UV1, textureCoords1)
        if (joints.isNotEmpty()) {
            attributes += VertexLayouts.MeshAttribute.JOINTS.location to VertexLayouts.MeshAttribute.JOINTS.type
            buffers += d.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, joints)
        }
        if (weights.isNotEmpty()) add(VertexLayouts.MeshAttribute.WEIGHTS, weights)

        val (vaoId, input) = track(d, attributes, buffers, indexBuffer)
        val vertexCount = if (indices.isNotEmpty()) indices.size else positions.size / 3
        return MeshPart(
            vaoId = vaoId, vertexCount = vertexCount, vertices = rawVertices, texCoords = textureCoords,
            texCoords1 = textureCoords1,
            normals = normals,
            tangents = tangents,
            colors = colors,
            joints = joints,
            weights = weights,
            indices = indices,
            material = material,
            inverseBindMatrices = inverseBindMatrices,
            enabledAttributes = attributes.mapTo(mutableListOf()) { it.first },
            input = input,
        )
    }

    /** Positions only, at location 0 (debug geometry, sky box, full-screen quads). */
    fun loadToVAO(positions: FloatArray, coordinateSize: Int, rawVertices: FloatArray = floatArrayOf()): MeshPart {
        val d = device()
        val type = when (coordinateSize) {
            1 -> AttributeType.FLOAT
            2 -> AttributeType.VEC2
            3 -> AttributeType.VEC3
            4 -> AttributeType.VEC4
            else -> throw IllegalArgumentException("coordinateSize must be 1 to 4, got $coordinateSize")
        }
        val buffer = d.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, positions)
        val (vaoId, input) = track(d, listOf(0 to type), listOf(buffer), null)
        return MeshPart(
            vaoId = vaoId,
            vertexCount = positions.size / coordinateSize,
            vertices = rawVertices,
            enabledAttributes = mutableListOf(0),
            input = input,
        )
    }

    private fun track(d: RhiDevice, attributes: List<Pair<Int, AttributeType>>, buffers: List<RhiBuffer>, indices: RhiBuffer?): Pair<Int, RhiVertexInput> {
        val layout = layouts.getOrPut(attributes) { d.createVertexLayout(VertexLayouts.mesh(attributes)) }
        val input = d.createVertexInput(layout, buffers, indices)
        val id = nextId++
        meshes[id] = GpuMeshBuffers(input, attributes, buffers, indices)
        return id to input
    }

    /** Their [MeshPart]s must not be drawn afterwards. */
    fun cleanUp() {
        meshes.values.forEach(::release)
        meshes.clear()
    }

    /** Unknown ids are ignored. */
    fun deleteVAO(vaoId: Int) {
        meshes.remove(vaoId)?.let(::release)
    }

    private fun release(mesh: GpuMeshBuffers) {
        mesh.instanced.values.forEach { it.close() }
        mesh.instanced.clear()
        mesh.input.close()
        mesh.indices?.close()
        mesh.vertexBuffers.forEach { it.close() }
    }
}
