package com.pafoid.skate.editor.terrain

import com.pafoid.skate.engine.terrain.TerrainRuntime
import com.pafoid.skate.engine.terrain.streaming.StreamingBudget
import com.pafoid.skate.engine.terrain.streaming.StreamingRings

object TerrainPins {
    fun pin(runtime: TerrainRuntime, chunks: Collection<Pair<Int, Int>>) {
        val layout = runtime.layout ?: return
        for ((cx, cz) in chunks) if (layout.isValidChunk(cx, cz)) runtime.pinned += cz * layout.chunksPerSide + cx
    }

    fun unpin(runtime: TerrainRuntime) = runtime.pinned.clear()

    data class Note(
        val requestedDetail: Float,
        val fittedDetail: Float,
        val budgetBytes: Long,
        val pinnedChunks: Int,
        val pinnedBytes: Long,
    ) {
        val detailReduced: Boolean get() = fittedDetail < requestedDetail

        val suggestSave: Boolean get() = pinnedChunks > 0
    }

    fun note(runtime: TerrainRuntime, rings: StreamingRings, budgetBytes: Long, bytesPerChunk: Long): Note? {
        if (!runtime.streamed) return null
        val layout = runtime.layout ?: return null
        val fitted = StreamingBudget.fit(rings, layout.chunkSize, bytesPerChunk, budgetBytes)
        val pinned = runtime.pinned.size
        val note = Note(rings.detail, fitted.detail, budgetBytes, pinned, pinned * bytesPerChunk)
        return note.takeIf { it.detailReduced || it.suggestSave }
    }
}
