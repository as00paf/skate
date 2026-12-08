package com.pafoid.skate.engine.render

import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.`3dModel`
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
 * Meshes built at runtime (fracture pieces, PHY-29 §6.4.3, REN-72; any procedural mesh) uploaded as [MeshPart]s that
 * a `RenderComponent` draws like an imported model, and released back to a pool when they go away.
 *
 * Buffers are pooled by size class: positions, UVs and normals by vertex count, indices by index count, both rounded
 * up to a power of two (at least [MIN_VERTICES] / [MIN_INDICES]). A released part's buffers and vertex input go back
 * to the pool and the next upload of the same class rewrites them, so breaking a row of crates allocates once. At most
 * [maxPooledBytes] stay pooled; beyond that a release frees its buffers.
 *
 * Uploads are limited to [frameBudgetTriangles] per frame (§6.4.3: 8192 triangles, about 0.2 ms): [tryUpload] returns
 * null once the frame's budget is spent, and the caller tries again next frame. A single mesh larger than the budget
 * is still accepted as the frame's first upload. The renderer calls [beginFrame].
 *
 * Main thread only (the render thread). Upload parts are not serialized: their model has an empty path (§6.4.3).
 */
class RuntimeMeshPool(
    private val device: () -> RhiDevice = RhiContext::require,
    var frameBudgetTriangles: Int = DEFAULT_FRAME_BUDGET,
    var maxPooledBytes: Long = DEFAULT_MAX_POOLED_BYTES,
) {
    /** A size class's GPU objects: three vertex streams, an index buffer and the vertex input over them. */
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
    private var scratch: ByteBuffer = ByteBuffer.allocateDirect(0)
    private var nextId = FIRST_ID

    /** Bytes held by free (pooled) slots. */
    var pooledBytes = 0L
        private set

    /** Parts currently uploaded and not released. */
    val liveCount: Int get() = live.size

    /** Buffers created so far (tests: pooling allocates once per size class). */
    var buffersCreated = 0
        private set

    private var trianglesThisFrame = 0

    /** Triangles still allowed this frame. */
    val remainingTriangles: Int get() = (frameBudgetTriangles - trianglesThisFrame).coerceAtLeast(0)

    fun beginFrame() { trianglesThisFrame = 0 }

    /**
     * Uploads a triangle mesh: [positions] and [normals] (x, y, z per vertex), [uvs] (u, v per vertex), [indices]
     * (three per triangle, counter-clockwise from outside). Returns null when this frame's budget can't take it.
     * Vertex colours are white (the mesh shader multiplies albedo by them, like an imported model's); tangents are
     * computed from the UVs ([MeshTangents]).
     */
    fun tryUpload(positions: FloatArray, normals: FloatArray, uvs: FloatArray, indices: IntArray, material: Material = Material()): MeshPart? {
        val triangles = indices.size / 3
        if (trianglesThisFrame > 0 && trianglesThisFrame + triangles > frameBudgetTriangles) return null
        return upload(positions, normals, uvs, indices, material)
    }

    /** [tryUpload] without the frame budget (loading, tools). */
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
        slot.indices.update(0, bytesOf(indices))
        trianglesThisFrame += indices.size / 3
        val part = MeshPart(
            vaoId = nextId++, vertexCount = indices.size, vertices = positions, texCoords = uvs, normals = normals,
            tangents = tangents, indices = indices, material = material, enabledAttributes = ATTRIBUTES.mapTo(mutableListOf()) { it.first },
            input = slot.input,
        )
        live[part] = slot
        return part
    }

    /** A model of runtime [parts] for a `RenderComponent` (empty path: never saved). */
    fun model(parts: List<MeshPart>): `3dModel` = `3dModel`(path = "", mesh = parts)

    /** Returns [part]'s buffers to the pool; parts not from this pool, or already released, are ignored. */
    fun release(part: MeshPart) {
        val slot = live.remove(part) ?: return
        if (pooledBytes + slot.bytes > maxPooledBytes) { slot.close(); return }
        free.getOrPut(key(slot.vertexCapacity, slot.indexCapacity)) { ArrayList() } += slot
        pooledBytes += slot.bytes
    }

    /** Releases every part of [model] (the debris piece expired). */
    fun release(model: `3dModel`) = model.mesh.forEach(::release)

    /** Frees every buffer, pooled or live (renderer teardown); live parts must not be drawn afterwards. */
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
        // White, written once: a pooled slot keeps it
        val colors = d.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, FloatArray(vertexCapacity * 4) { 1f }).also { buffersCreated++ }
        val indices = buffer(BufferUsage.INDEX, indexCapacity * 4L)
        val l = layout ?: d.createVertexLayout(VertexLayouts.mesh(ATTRIBUTES)).also { layout = it }
        // Stream order matches the attribute order of the layout
        val input = d.createVertexInput(l, listOf(positions, uvs, normals, tangents, colors), indices)
        return Slot(vertexCapacity, indexCapacity, positions, uvs, normals, tangents, colors, indices, input)
    }

    private fun bytesOf(indices: IntArray): ByteBuffer {
        val bytes = indices.size * 4
        if (scratch.capacity() < bytes) scratch = ByteBuffer.allocateDirect(Integer.highestOneBit(bytes - 1) shl 1).order(ByteOrder.nativeOrder())
        scratch.clear()
        scratch.asIntBuffer().put(indices)
        scratch.limit(bytes)
        return scratch
    }

    companion object {
        /** §6.4.3: pieces uploaded per frame. */
        const val DEFAULT_FRAME_BUDGET = 8192
        const val DEFAULT_MAX_POOLED_BYTES = 16L * 1024 * 1024
        const val MIN_VERTICES = 64
        const val MIN_INDICES = 192

        /** Ids of runtime parts ([MeshPart.vaoId], sort keys) start here, apart from `VAOLoader`'s. */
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

        /** The engine's pool: the renderer resets its budget each frame and clears it on teardown. */
        val shared = RuntimeMeshPool()

        /** The size class holding [count]: the next power of two, at least [min]. */
        fun classOf(count: Int, min: Int): Int {
            if (count <= min) return min
            return Integer.highestOneBit(count - 1) shl 1
        }

        private fun key(vertices: Int, indices: Int): Long = (vertices.toLong() shl 32) or indices.toLong()
    }
}
