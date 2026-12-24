package com.pafoid.skate.engine.render

import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.render.data.VertexLayouts
import com.pafoid.skate.engine.render.rhi.BufferDesc
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.RhiBuffer
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import com.pafoid.skate.engine.render.rhi.RhiVertexLayout
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.IdentityHashMap

/**
 * Buffers pooled by power-of-two size, so breaking a row of crates allocates once. [tryUpload] returns null once
 * [frameBudgetTriangles] is spent, except for the frame's first upload.
 */
class RuntimeMeshPool(
    private val device: () -> RhiDevice = RhiContext::require,
    var frameBudgetTriangles: Int = DEFAULT_FRAME_BUDGET,
    var maxPooledBytes: Long = DEFAULT_MAX_POOLED_BYTES,
) {
    private class Slot(
        val vertexCapacity: Int,
        val indexCapacity: Int,
        val positions: RhiBuffer,
        val uvs: RhiBuffer,
        val normals: RhiBuffer,
        val tangents: RhiBuffer,
        val colors: RhiBuffer,
        val indices: RhiBuffer,
        val input: RhiVertexInput,
    ) {
        val bytes: Long get() = vertexCapacity * VERTEX_BYTES + indexCapacity * 4L
        fun close() { input.close(); positions.close(); uvs.close(); normals.close(); tangents.close(); colors.close(); indices.close() }
    }

    private val free = HashMap<Long, ArrayList<Slot>>()
    private val live = IdentityHashMap<MeshPart, Slot>()
    private var layout: RhiVertexLayout? = null
    private val scratch = IndexScratch()
    private var nextId = FIRST_ID

    /** Bytes held by free (pooled) slots. */
    var pooledBytes = 0L
        private set

    val liveCount: Int get() = live.size

    /** Tests: pooling allocates once per size class. */
    var buffersCreated = 0
        private set

    private var trianglesThisFrame = 0

    val remainingTriangles: Int get() = (frameBudgetTriangles - trianglesThisFrame).coerceAtLeast(0)

    fun beginFrame() { trianglesThisFrame = 0 }

    /**
     * Indices are counter-clockwise from outside. Returns null when this frame's budget can't take it. Vertex colours
     * are white (the mesh shader multiplies albedo by them); tangents come from the UVs.
     */
    fun tryUpload(positions: FloatArray, normals: FloatArray, uvs: FloatArray, indices: IntArray, material: Material = Material()): MeshPart? {
        val triangles = indices.size / 3
        if (trianglesThisFrame > 0 && trianglesThisFrame + triangles > frameBudgetTriangles) return null
        return upload(positions, normals, uvs, indices, material)
    }

    /** Without the frame budget (loading, tools). */
    fun upload(positions: FloatArray, normals: FloatArray, uvs: FloatArray, indices: IntArray, material: Material = Material()): MeshPart {
        val vertices = positions.size / 3
        require(positions.size % 3 == 0 && normals.size == positions.size && uvs.size == vertices * 2) {
            "positions, normals and uvs must describe the same vertices"
        }
        require(indices.isNotEmpty() && indices.size % 3 == 0) { "indices must hold whole triangles" }
        val slot = take(classOf(vertices, MIN_VERTICES), classOf(indices.size, MIN_INDICES))
        slot.positions.update(0, positions)
        slot.normals.update(0, normals)
        slot.uvs.update(0, uvs)
        val tangents = MeshTangents.compute(positions, normals, uvs, indices)
        slot.tangents.update(0, tangents)
        slot.indices.update(0, scratch.bytesOf(indices))
        trianglesThisFrame += indices.size / 3
        val part = MeshPart(
            vaoId = nextId++, vertexCount = indices.size, vertices = positions, texCoords = uvs, normals = normals,
            tangents = tangents, indices = indices, material = material, enabledAttributes = ATTRIBUTES.mapTo(mutableListOf()) { it.first },
            input = slot.input,
        )
        live[part] = slot
        return part
    }

    /**
     * Uploads the vertices, normals and tangents of [part] again after they changed in place. False when this pool does
     * not hold it (any more).
     */
    fun update(part: MeshPart): Boolean {
        val slot = live[part] ?: return false
        slot.positions.update(0, part.vertices)
        slot.normals.update(0, part.normals)
        slot.tangents.update(0, part.tangents)
        part.revision++
        return true
    }

    fun isLive(part: MeshPart): Boolean = live.containsKey(part)

    /** Empty path: never saved. */
    fun model(parts: List<MeshPart>): `3dModel` = `3dModel`(path = "", mesh = parts)

    /** Parts not from this pool, or already released, are ignored. */
    fun release(part: MeshPart) {
        val slot = live.remove(part) ?: return
        if (pooledBytes + slot.bytes > maxPooledBytes) { slot.close(); return }
        free.getOrPut(key(slot.vertexCapacity, slot.indexCapacity)) { ArrayList() } += slot
        pooledBytes += slot.bytes
    }

    fun release(model: `3dModel`) = model.mesh.forEach(::release)

    /** Live parts must not be drawn afterwards. */
    fun clear() {
        for (slots in free.values) slots.forEach { it.close() }
        free.clear()
        live.values.forEach { it.close() }
        live.clear()
        layout?.close()
        layout = null
        pooledBytes = 0
        trianglesThisFrame = 0
    }

    /**
     * The white vertex colours are written once: a pooled slot keeps them. Stream order matches the attribute order
     * of the layout.
     */
    private fun take(vertexCapacity: Int, indexCapacity: Int): Slot {
        val pooled = free[key(vertexCapacity, indexCapacity)]?.removeLastOrNull()
        if (pooled != null) {
            pooledBytes -= pooled.bytes
            return pooled
        }
        val d = device()
        fun buffer(usage: BufferUsage, bytes: Long) = d.createBuffer(BufferDesc(usage, bytes, BufferUpdate.DYNAMIC)).also { buffersCreated++ }
        val positions = buffer(BufferUsage.VERTEX, vertexCapacity * 12L)
        val uvs = buffer(BufferUsage.VERTEX, vertexCapacity * 8L)
        val normals = buffer(BufferUsage.VERTEX, vertexCapacity * 12L)
        val tangents = buffer(BufferUsage.VERTEX, vertexCapacity * 12L)
        val colors = d.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, FloatArray(vertexCapacity * 4) { 1f }).also { buffersCreated++ }
        val indices = buffer(BufferUsage.INDEX, indexCapacity * 4L)
        val l = layout ?: d.createVertexLayout(VertexLayouts.mesh(ATTRIBUTES)).also { layout = it }
        val input = d.createVertexInput(l, listOf(positions, uvs, normals, tangents, colors), indices)
        return Slot(vertexCapacity, indexCapacity, positions, uvs, normals, tangents, colors, indices, input)
    }

    companion object {
        const val DEFAULT_FRAME_BUDGET = 8192
        const val DEFAULT_MAX_POOLED_BYTES = 16L * 1024 * 1024
        const val MIN_VERTICES = 64
        const val MIN_INDICES = 192

        /** Kept apart from `VAOLoader`'s ids. */
        const val FIRST_ID = 1 shl 30

        private val ATTRIBUTES = listOf(
            VertexLayouts.MeshAttribute.POSITION.location to VertexLayouts.MeshAttribute.POSITION.type,
            VertexLayouts.MeshAttribute.UV.location to VertexLayouts.MeshAttribute.UV.type,
            VertexLayouts.MeshAttribute.NORMAL.location to VertexLayouts.MeshAttribute.NORMAL.type,
            VertexLayouts.MeshAttribute.TANGENT.location to VertexLayouts.MeshAttribute.TANGENT.type,
            VertexLayouts.MeshAttribute.COLOR.location to VertexLayouts.MeshAttribute.COLOR.type,
        )

        /** Positions 12 + UVs 8 + normals 12 + tangents 12 + colours 16. */
        private const val VERTEX_BYTES = 60L

        /** The renderer resets its budget each frame and clears it on teardown. */
        val shared = RuntimeMeshPool()

        /** The next power of two, at least [min]. */
        fun classOf(count: Int, min: Int): Int {
            if (count <= min) return min
            return Integer.highestOneBit(count - 1) shl 1
        }

        private fun key(vertices: Int, indices: Int): Long = (vertices.toLong() shl 32) or indices.toLong()
    }
}

private class IndexScratch {
    private var buffer: ByteBuffer = ByteBuffer.allocateDirect(0)

    fun bytesOf(indices: IntArray): ByteBuffer {
        val bytes = indices.size * 4
        if (buffer.capacity() < bytes) {
            buffer = ByteBuffer.allocateDirect(Integer.highestOneBit(bytes - 1) shl 1).order(ByteOrder.nativeOrder())
        }
        buffer.clear()
        buffer.asIntBuffer().put(indices)
        buffer.limit(bytes)
        return buffer
    }
}
