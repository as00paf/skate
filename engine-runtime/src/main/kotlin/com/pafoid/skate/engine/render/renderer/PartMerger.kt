package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.material.MaterialGroupKey
import java.util.IdentityHashMap

/**
 * A model's parts that share material values and vertex attributes, concatenated into one part, so a model split into
 * pieces only for hiding them (a character's body parts) draws once per material instead of once per piece. Built on
 * first use from the parts' CPU arrays, uploaded once and kept without them. A component that hides or overrides a
 * part draws the model's own parts. Blended parts keep their own draws and order.
 */
class PartMerger(private val loader: () -> VAOLoader?) {
    /** Off: every model draws its own parts. */
    var enabled = true

    private class Entry(val source: List<MeshPart>, val parts: List<MeshPart>, val created: List<MeshPart>) {
        var lastFrame = 0L
    }

    private data class MergeKey(val material: MaterialGroupKey, val attributes: Int)

    private val entries = IdentityHashMap<`3dModel`, Entry>()
    private val key = MaterialGroupKey()
    private var frame = 0L

    fun partsOf(renderComponent: RenderComponent, model: `3dModel`): List<MeshPart> {
        val mesh = model.mesh
        if (!merges(renderComponent, mesh)) return mesh
        var entry = entries[model]
        if (entry == null || entry.source !== mesh) {
            entry?.let(::release)
            entry = build(model, mesh)
            entries[model] = entry
        }
        entry.lastFrame = frame
        return entry.parts
    }

    private fun merges(rc: RenderComponent, mesh: List<MeshPart>): Boolean {
        val whole = rc.hiddenParts.isEmpty() && rc.materialOverrides.isEmpty()
        return enabled && mesh.size >= 2 && whole
    }

    fun beginFrame() {
        frame++
        if (frame % EVICT_CHECK_FRAMES != 0L) return
        val it = entries.values.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (frame - e.lastFrame > EVICT_AFTER_FRAMES) {
                release(e)
                it.remove()
            }
        }
    }

    fun destroy() {
        entries.values.forEach(::release)
        entries.clear()
    }

    private fun release(entry: Entry) {
        val l = loader() ?: return
        entry.created.forEach { l.deleteVAO(it.vaoId) }
    }

    private fun build(model: `3dModel`, mesh: List<MeshPart>): Entry {
        val l = loader()
        val order = if (l == null) emptyList() else runsOf(model, mesh)
        if (l == null || order.size == mesh.size) return Entry(mesh, mesh, emptyList())
        val created = ArrayList<MeshPart>()
        val result = order.map { run ->
            if (run.size == 1) run[0] else merge(l, run).also { created += it }
        }
        return Entry(mesh, result, created)
    }

    /** Parts that cannot merge are runs of one, in place; each merged run sits where its first part was. */
    private fun runsOf(model: `3dModel`, mesh: List<MeshPart>): List<List<MeshPart>> {
        val runs = HashMap<MergeKey, MutableList<MeshPart>>()
        val order = ArrayList<MutableList<MeshPart>>(mesh.size)
        for (part in mesh) {
            val mask = mergeAttributeMask(part)
            if (mask < 0 || part.material.alphaMode == AlphaMode.BLEND || part.input == null) {
                order += mutableListOf(part)
            } else {
                val k = MergeKey(key.set(model, part.material, 1f).copy(), mask)
                runs.getOrPut(k) { ArrayList<MeshPart>().also { order += it } } += part
            }
        }
        return order
    }

    private fun merge(loader: VAOLoader, run: List<MeshPart>): MeshPart {
        val vertices = run.sumOf { it.vertices.size / 3 }
        fun floats(per: Int, of: (MeshPart) -> FloatArray): FloatArray {
            if (of(run[0]).isEmpty()) return EMPTY_FLOATS
            val out = FloatArray(vertices * per)
            var o = 0
            for (p in run) {
                val a = of(p)
                a.copyInto(out, o)
                o += a.size
            }
            return out
        }
        val joints = if (run[0].joints.isEmpty()) EMPTY_INTS else concatJoints(run, vertices)
        val indices = IntArray(run.sumOf { it.indices.size })
        var o = 0
        var base = 0
        for (p in run) {
            for (i in p.indices) indices[o++] = i + base
            base += p.vertices.size / 3
        }
        val merged = loader.loadToVAO(
            positions = floats(3) { it.vertices }, textureCoords = floats(2) { it.texCoords },
            normals = floats(3) { it.normals }, indices = indices, tangents = floats(3) { it.tangents },
            colors = floats(4) { it.colors }, textureCoords1 = floats(2) { it.texCoords1 }, joints = joints,
            weights = floats(4) { it.weights }, material = run[0].material,
        )
        return merged.copy(
            vertices = EMPTY_FLOATS, texCoords = EMPTY_FLOATS, texCoords1 = EMPTY_FLOATS, normals = EMPTY_FLOATS,
            tangents = EMPTY_FLOATS, colors = EMPTY_FLOATS, joints = EMPTY_INTS, weights = EMPTY_FLOATS,
            indices = EMPTY_INTS,
        )
    }
}

private fun concatJoints(run: List<MeshPart>, vertices: Int): IntArray {
    val out = IntArray(vertices * 4)
    var o = 0
    for (p in run) {
        p.joints.copyInto(out, o)
        o += p.joints.size
    }
    return out
}

/**
 * One bit per non-empty vertex array; -1 when the part cannot merge: no CPU positions, no indices, an array whose
 * length does not match the vertex count, or an index out of range.
 */
internal fun mergeAttributeMask(part: MeshPart): Int {
    val n = part.vertices.size / 3
    val arrays = intArrayOf(
        part.texCoords.size, 2, part.normals.size, 3, part.tangents.size, 3, part.colors.size, 4,
        part.texCoords1.size, 2, part.joints.size, 4, part.weights.size, 4,
    )
    var mask = if (hasIndexedPositions(part, n)) 0 else -1
    var bit = 0
    while (mask >= 0 && bit < arrays.size / 2) {
        val size = arrays[bit * 2]
        mask = when (size) {
            0 -> mask
            n * arrays[bit * 2 + 1] -> mask or (1 shl bit)
            else -> -1
        }
        bit++
    }
    return mask
}

private fun hasIndexedPositions(part: MeshPart, n: Int): Boolean {
    val positions = n > 0 && part.vertices.size == n * 3
    val indexed = part.indices.isNotEmpty() && part.indices.size == part.vertexCount
    return positions && indexed && part.indices.all { it in 0 until n }
}

private val EMPTY_FLOATS = FloatArray(0)
private val EMPTY_INTS = IntArray(0)
private const val EVICT_CHECK_FRAMES = 120L
private const val EVICT_AFTER_FRAMES = 300L
