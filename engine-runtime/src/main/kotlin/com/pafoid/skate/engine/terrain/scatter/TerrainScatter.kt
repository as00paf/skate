package com.pafoid.skate.engine.terrain.scatter

import com.pafoid.skate.engine.terrain.ScatterInstance
import com.pafoid.skate.engine.terrain.TerrainChunkData
import com.pafoid.skate.engine.terrain.TerrainRuntime

/** Removal writes a `DESTROYED` record, so the item stays gone across unloads and saves. */
object TerrainScatter {
    /** Null when its rule is unknown. */
    fun keyOf(runtime: TerrainRuntime, chunk: TerrainChunkData, item: ScatterInstance): ScatterItemKey? {
        val rule = runtime.generator?.scatterEntries?.getOrNull(item.rule)?.rule ?: return null
        return ScatterItemKey(rule.id, chunk.cx, chunk.cz, item.key)
    }

    /** If its chunk is resident. */
    fun find(runtime: TerrainRuntime, key: ScatterItemKey): ScatterInstance? {
        val chunk = runtime.chunk(key.cx, key.cz) ?: return null
        val entries = runtime.generator?.scatterEntries ?: return null
        return chunk.scatter.firstOrNull { it.key == key.ordinal && entries.getOrNull(it.rule)?.rule?.id == key.ruleId }
    }

    /** Until its rule's respawn time; false when it isn't placed. */
    fun remove(runtime: TerrainRuntime, key: ScatterItemKey): Boolean {
        val item = find(runtime, key) ?: return false
        val chunk = runtime.chunk(key.cx, key.cz) ?: return false
        runtime.scatterState.destroy(key, item.x, item.z, runtime.stateTime)
        recordFingerprints(runtime, chunk)
        return true
    }

    /** For validation after a patch. */
    fun recordFingerprints(runtime: TerrainRuntime, chunk: TerrainChunkData) {
        val g = runtime.generator ?: return
        for (e in g.scatterEntries) runtime.scatterState.setFingerprint(chunk.cx, chunk.cz, e.rule.id, ScatterFingerprint.of(g.projectSeed, g.seedName, g.seedOffset, e.rule, chunk))
    }

    /** It has a record. */
    fun hidden(runtime: TerrainRuntime, chunk: TerrainChunkData, item: ScatterInstance): Boolean =
        runtime.scatterState.chunkCount > 0 && keyOf(runtime, chunk, item)?.let(runtime.scatterState::hidesPlaced) == true
}
