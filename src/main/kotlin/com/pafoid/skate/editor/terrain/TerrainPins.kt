package com.pafoid.skate.editor.terrain

import com.pafoid.skate.engine.terrain.TerrainRuntime
import com.pafoid.skate.engine.terrain.streaming.StreamingBudget
import com.pafoid.skate.engine.terrain.streaming.StreamingRings

/**
 * EDT-95 (REN-28 §15.7): chunks with unsaved edits are pinned in [TerrainRuntime.pinned], so streaming never evicts
 * them (which would drop the edits) until the terrain asset is saved. The brush pins the chunks a stroke touches, as
 * it touches them; undo and redo pin the chunks they write back; a successful asset save unpins them all.
 */
object TerrainPins {
    /** Pins chunks ([cx], [cz]) of [runtime]: their edits are not saved yet. */
    fun pin(runtime: TerrainRuntime, chunks: Collection<Pair<Int, Int>>) {
        val layout = runtime.layout ?: return
        for ((cx, cz) in chunks) if (layout.isValidChunk(cx, cz)) runtime.pinned += cz * layout.chunksPerSide + cx
    }

    /** The terrain was saved: its edits are in the asset, so streaming may unload and reload those chunks. */
    fun unpin(runtime: TerrainRuntime) = runtime.pinned.clear()

    /**
     * What the inspector says about a streamed terrain's memory (REN-28 §15.4, §15.7): the detail radius the streamer
     * uses after fitting [rings] to [budgetBytes], and the chunks kept loaded for unsaved edits.
     */
    data class Note(
        val requestedDetail: Float,
        val fittedDetail: Float,
        val budgetBytes: Long,
        val pinnedChunks: Int,
        val pinnedBytes: Long,
    ) {
        val detailReduced: Boolean get() = fittedDetail < requestedDetail

        /** Pinned chunks hold memory on top of the detail ring: saving frees them. */
        val suggestSave: Boolean get() = pinnedChunks > 0
    }

    /**
     * The note for [runtime], or null when it does not stream or there is nothing to say. Mirrors
     * `TerrainStreamingSystem`'s fit: [bytesPerChunk] is a resident chunk's size, [budgetBytes] the system's CPU budget.
     */
    fun note(runtime: TerrainRuntime, rings: StreamingRings, budgetBytes: Long, bytesPerChunk: Long): Note? {
        if (!runtime.streamed) return null
        val layout = runtime.layout ?: return null
        val fitted = StreamingBudget.fit(rings, layout.chunkSize, bytesPerChunk, budgetBytes)
        val pinned = runtime.pinned.size
        val note = Note(rings.detail, fitted.detail, budgetBytes, pinned, pinned * bytesPerChunk)
        return note.takeIf { it.detailReduced || it.suggestSave }
    }
}
