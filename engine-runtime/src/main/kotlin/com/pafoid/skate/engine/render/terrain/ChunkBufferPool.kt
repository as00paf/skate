package com.pafoid.skate.engine.render.terrain

import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.RhiBuffer
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import com.pafoid.skate.engine.render.rhi.RhiVertexLayout
import com.pafoid.skate.engine.terrain.TerrainChunkData

/**
 * Every slot owns a stream buffer for one chunk and one vertex input per LOD. Loading a chunk is an `update` into a
 * free slot, never a buffer creation once the pool is warm (no streaming hitch). One pool per chunk size.
 */
class ChunkBufferPool(
    val mesh: TerrainMeshBuilder,
    private val device: RhiDevice,
    private val layout: RhiVertexLayout,
) : AutoCloseable {
    class Slot(val stream: RhiBuffer, val inputs: List<RhiVertexInput>)

    val grid: RhiBuffer = device.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, mesh.gridVertices())
    val lodIndexCounts: IntArray = IntArray(mesh.lodCount)
    val lodIndices: List<RhiBuffer> = List(mesh.lodCount) { lod ->
        val indices = mesh.lodIndices(lod)
        lodIndexCounts[lod] = indices.size
        device.createBuffer(BufferUsage.INDEX, BufferUpdate.STATIC, indices)
    }

    private val free = ArrayDeque<Slot>()
    private val all = ArrayList<Slot>()
    private val staging = FloatArray(mesh.vertexCount * TerrainMeshBuilder.STREAM_FLOATS)

    val slotCount: Int get() = all.size
    val freeCount: Int get() = free.size

    fun acquire(): Slot = free.removeFirstOrNull() ?: run {
        val stream = device.createBuffer(BufferUsage.VERTEX, BufferUpdate.DYNAMIC, FloatArray(staging.size))
        Slot(stream, lodIndices.map { device.createVertexInput(layout, listOf(grid, stream), it) }).also { all += it }
    }

    fun release(slot: Slot) { free.addLast(slot) }

    fun upload(slot: Slot, data: TerrainChunkData) {
        mesh.stream(data, staging)
        slot.stream.update(0L, staging)
    }

    override fun close() {
        for (s in all) { s.inputs.forEach { it.close() }; s.stream.close() }
        all.clear(); free.clear()
        lodIndices.forEach { it.close() }
        grid.close()
    }
}
