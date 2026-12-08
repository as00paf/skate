package com.pafoid.skate.engine.render.vegetation

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.render.instancing.InstancePacking
import com.pafoid.skate.engine.terrain.ScatterInstance
import com.pafoid.skate.engine.terrain.ScatterRule
import com.pafoid.skate.engine.terrain.TerrainChunkData
import com.pafoid.skate.engine.terrain.scatter.TerrainScatter
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.IdentityHashMap

/**
 * Terrain vegetation (REN-29 §4.5): scatter rules with a `foliageType` (biome vegetation) become one foliage cell per
 * resident terrain chunk, drawn by the [VegetationRenderer] as a patch keyed by the chunk. A chunk's cell is rebuilt
 * when its scatter list or remembered scatter state changes, or the terrain moves; it goes away with the chunk, so
 * terrain foliage streams with the terrain (REN-28 §15). Items with a record (taken, destroyed) are not drawn, like
 * scatter models. Placement is REN-28's `ScatterPlacer`; this only packs the instances.
 */
class TerrainFoliage {

    private class Entry(
        val source: List<ScatterInstance>,
        val stateVersion: Int,
        val position: Vector3f,
        val rules: List<ScatterRule>,
        val cell: FoliageCell?,
        val version: Int,
    )

    private val chunks = IdentityHashMap<TerrainChunkData, Entry>()
    private val seen = java.util.Collections.newSetFromMap(IdentityHashMap<TerrainChunkData, Boolean>())
    private val world = Matrix4f()
    private val align = Quaternionf()
    private val identity = Quaternionf()
    private val normal = Vector3f()
    private var nextVersion = 1

    /** Chunk cells built since the start (tests, stats). */
    var builds = 0
        private set

    fun beginCollect() { seen.clear() }

    /** Adds a draw per resident chunk of [terrain] (at [position]) holding foliage, building cells as needed. */
    fun collect(go: GameObject, terrain: TerrainComponent, position: Vector3f, out: MutableList<VegetationRenderer.Draw>) {
        val runtime = terrain.runtime
        val entries = runtime.generator?.scatterEntries ?: return
        if (entries.none { it.rule.foliageType.isNotBlank() }) return
        val rules = entries.map { it.rule }
        val types: List<String?> = rules.map { r -> r.foliageType.takeIf { it.isNotBlank() } }
        for (chunk in runtime.chunks) {
            if (chunk.scatter.isEmpty()) continue
            seen += chunk
            val stateVersion = runtime.scatterState.chunkVersion(chunk.cx, chunk.cz)
            var entry = chunks[chunk]
            if (entry == null || entry.source !== chunk.scatter || entry.stateVersion != stateVersion || entry.position != position || entry.rules != rules) {
                val cell = build(chunk, rules) { item -> TerrainScatter.hidden(runtime, chunk, item) }.takeUnless { it.isEmpty }
                entry = Entry(chunk.scatter, stateVersion, Vector3f(position), rules, cell?.also { offset(it, position) }, nextVersion++)
                chunks[chunk] = entry
                builds++
            }
            val cell = entry.cell ?: continue
            out += VegetationRenderer.Draw(chunk, go, listOf(cell), types, entry.version)
        }
    }

    /** Drops the cells of chunks no longer resident (call after every terrain's [collect]). */
    fun endCollect() {
        chunks.keys.retainAll(seen)
    }

    fun clear() { chunks.clear(); seen.clear() }

    /** The foliage items of [chunk] (terrain-local), one cell layer per rule (rules without a foliage type stay empty). */
    fun build(chunk: TerrainChunkData, rules: List<ScatterRule>, hidden: (ScatterInstance) -> Boolean = { false }): FoliageCell {
        val cell = FoliageCell(chunk.cx, chunk.cz, rules.size)
        for (item in chunk.scatter) {
            val rule = rules.getOrNull(item.rule) ?: continue
            if (rule.foliageType.isBlank() || hidden(item)) continue
            normal.set(item.nx, item.ny, item.nz)
            align.identity().rotationTo(WORLD_UP, normal).nlerp(identity, 1f - rule.alignToNormal.coerceIn(0f, 1f))
            world.translation(item.x, item.y, item.z).rotate(align).rotateY(item.yaw).scale(item.scale)
            val layer = cell.layers[item.rule]
            val offset = layer.append(item.scale)
            // Item keys repeat per chunk: the chunk goes into the per-instance tint and wind phase
            val id = item.key xor (chunk.cx * 73856093) xor (chunk.cz * 19349663)
            InstancePacking.put(world, layer.data, offset, tint = hash(id, 0x5bd1e995) * 2f - 1f, random = item.random, windPhase = hash(id, 0x27d4eb2d), lodFade = 1f)
            cell.include(item.x, item.y, item.z)
        }
        return cell
    }

    /** Moves a terrain-local [cell] to the terrain at [position] (instance translations and bounds). */
    private fun offset(cell: FoliageCell, position: Vector3f) {
        for (layer in cell.layers) for (i in 0 until layer.count) {
            val o = i * InstancePacking.FLOATS
            layer.data[o + 3] += position.x; layer.data[o + 7] += position.y; layer.data[o + 11] += position.z
        }
        cell.minX += position.x; cell.minY += position.y; cell.minZ += position.z
        cell.maxX += position.x; cell.maxY += position.y; cell.maxZ += position.z
    }

    private fun hash(key: Int, salt: Int): Float {
        var h = key * -0x61c88647 xor salt
        h = h xor (h ushr 15)
        h *= 0x2c1b3c6d
        h = h xor (h ushr 12)
        return (h ushr 8) / 16777216f
    }
}
